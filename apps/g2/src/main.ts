import {
  CreateStartUpPageContainer,
  TextContainerProperty,
  TextContainerUpgrade,
  waitForEvenAppBridge,
  type EvenHubEvent,
} from '@evenrealities/even_hub_sdk'

import { classify, Dedupe, type Action } from './events.ts'
import { PollHealth } from './gestures.ts'
import { holdScreen, offlineScreen, pairScreen, type Blocks } from './layout.ts'
import { probeHits } from './probe.ts'

type Block = { text: string; brightness: number }
type ScreenModel = {
  version: number
  screenVersion: number
  screen: string
  orderId: string | null
  header: Block
  body: Block
  hint: Block
  releaseLocked: boolean
  inputs: Record<string, string | null>
}

const probe = new URLSearchParams(window.location.search).get('probe') === '1'
const capture = new URLSearchParams(window.location.search).get('capture') === '1'
const api = new URLSearchParams(window.location.search).get('api') ?? 'http://127.0.0.1:18080'
const exitMode = 1
const tokenKey = 'clearsight.session'
const status = document.querySelector<HTMLElement>('#status')
const dedupe = new Dedupe()
const health = new PollHealth()

let token: string | null = null
let current: ScreenModel | null = null
let holdStart: number | null = null
let polling = false

function setStatus(text: string): void {
  if (status) status.textContent = text
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

const bridge = await waitForEvenAppBridge()

if (probe) {
  console.log('[clearsight] probe-env ' + JSON.stringify({ eventSource: typeof EventSource }))
}

const header = container(1, 'header', 0, 0, 40, 'CLEARSIGHT', 4, 0)
const body = container(2, 'body', 0, 44, 200, 'Starting', 3, 1)
const hint = container(3, 'hint', 0, 252, 36, 'Double press: exit', 2, 0)

const result = await bridge.createStartUpPageContainer(new CreateStartUpPageContainer({
  containerTotalNum: 3,
  textObject: [header, body, hint],
}))

if (result !== 0) {
  console.error('[clearsight] createStartUpPageContainer failed', result)
  setStatus('The glasses page failed to start.')
} else {
  console.log('[clearsight] ready')
  setStatus('Bridge ready.')
  const stored = await bridge.getLocalStorage(tokenKey)
  if (stored && stored.startsWith('st_')) {
    token = stored
    void pollLoop()
  } else {
    void pairLoop()
  }
}

bridge.onEvenHubEvent((event: EvenHubEvent) => {
  if (probe) {
    for (const hit of probeHits(event)) {
      console.log('[clearsight] probe ' + JSON.stringify(hit))
    }
  }
  const action = classify(event)
  if (!action || !dedupe.accept(action, Date.now())) return
  void onAction(action)
})

function container(
  id: number,
  name: string,
  x: number,
  y: number,
  height: number,
  content: string,
  brightness: number,
  capture: number,
): TextContainerProperty {
  return new TextContainerProperty({
    xPosition: x,
    yPosition: y,
    width: 576,
    height,
    borderWidth: 0,
    paddingLength: 4,
    containerID: id,
    containerName: name,
    content,
    textColor: brightness,
    isEventCapture: capture,
  })
}

async function draw(blocks: Blocks, brightness: [number, number, number] = [4, 3, 2]): Promise<void> {
  await upgrade(1, 'header', blocks.header, brightness[0])
  await upgrade(2, 'body', blocks.body, brightness[1])
  await upgrade(3, 'hint', blocks.hint, brightness[2])
}

async function upgrade(id: number, name: string, content: string, brightness: number): Promise<void> {
  await bridge.textContainerUpgrade(new TextContainerUpgrade({
    containerID: id,
    containerName: name,
    content,
    textColor: brightness,
  }))
}

async function pairLoop(): Promise<void> {
  try {
    const response = await fetch(api + '/api/v1/pair/start', { method: 'POST' })
    if (!response.ok) {
      await draw({ header: 'CLEARSIGHT', body: 'Pairing unavailable\nRetrying', hint: 'Double press: exit' })
      await sleep(2000)
      return pairLoop()
    }
    const started = await response.json() as { pairingId: string; code: string }
    if (capture) console.log('[clearsight] pair-code ' + started.code)
    await draw(pairScreen(started.code))
    setStatus('Pair code on the glasses.')
    for (;;) {
      await sleep(1000)
      const poll = await fetch(api + '/api/v1/pair/' + started.pairingId)
      if (!poll.ok) continue
      const body = await poll.json() as { status: string; sessionToken?: string }
      if (body.status === 'PAIRED' && body.sessionToken) {
        token = body.sessionToken
        await bridge.setLocalStorage(tokenKey, token)
        void pollLoop()
        return
      }
      if (body.status === 'EXPIRED') return pairLoop()
    }
  } catch {
    await draw({ header: 'CLEARSIGHT', body: 'Pairing unavailable\nRetrying', hint: 'Double press: exit' })
    await sleep(2000)
    return pairLoop()
  }
}

async function pollLoop(): Promise<void> {
  if (polling) return
  polling = true
  for (;;) {
    if (!token) return
    try {
      const since = current == null ? '' : '?since=' + current.version
      const response = await fetch(api + '/api/v1/screen' + since, { headers: auth() })
      if (response.status === 401) {
        token = null
        current = null
        polling = false
        await bridge.setLocalStorage(tokenKey, '')
        void pairLoop()
        return
      }
      if (response.status === 204) {
        health.record(true)
        if (current && holdStart == null && !health.offline) {
          await draw({ header: current.header.text, body: current.body.text, hint: current.hint.text })
        }
      } else if (response.ok) {
        health.record(true)
        show(await response.json() as ScreenModel)
      } else {
        health.record(false)
      }
    } catch {
      health.record(false)
    }
    if (health.offline) await draw(offlineScreen())
    await sleep(1000)
  }
}

function show(model: ScreenModel): void {
  const changed = current?.screen !== model.screen || current?.screenVersion !== model.screenVersion
  current = model
  if (holdStart != null) return
  void draw(
    { header: model.header.text, body: model.body.text, hint: model.hint.text },
    [model.header.brightness, model.body.brightness, model.hint.brightness],
  )
  if (changed) console.log(`[clearsight] SCREEN ${model.screen} v${model.screenVersion}`)
  setStatus(model.screen + ' ' + model.header.text)
}

async function onAction(action: Action): Promise<void> {
  if (action === 'DOUBLE_CLICK') {
    const confirming = current?.screen === 'S8c'
    if (token && health.allowsRelease()) await send('DOUBLE_CLICK')
    if (!confirming) await bridge.shutDownPageContainer(exitMode)
    return
  }
  if (!token || !health.allowsRelease()) return
  if (action === 'LONG_PRESS_START') {
    if (current?.releaseLocked || current?.inputs.LONG_PRESS == null) return
    holdStart = Date.now()
    await draw(holdScreen())
    await send('LONG_PRESS_START', undefined, false)
    return
  }
  if (action === 'LONG_PRESS_END') {
    if (holdStart == null) return
    const clientHoldMs = Date.now() - holdStart
    holdStart = null
    await send('LONG_PRESS_END', clientHoldMs, true)
    return
  }
  if (action === 'CLICK' || action === 'SWIPE_UP' || action === 'SWIPE_DOWN') {
    await send(action)
  }
}

async function send(action: Action, clientHoldMs?: number, apply = true): Promise<void> {
  if (!token || !current?.orderId) return
  const response = await fetch(api + '/api/v1/input', {
    method: 'POST',
    headers: { ...auth(), 'Content-Type': 'application/json' },
    body: JSON.stringify({
      orderId: current.orderId,
      screenVersion: current.screenVersion,
      action,
      clientHoldMs,
    }),
  })
  if (response.ok && apply) {
    const body = await response.json() as { screen?: ScreenModel }
    if (body.screen) show(body.screen)
  } else if (!response.ok) {
    current = null
  }
}

function auth(): Record<string, string> {
  return token ? { Authorization: 'Bearer ' + token } : {}
}
