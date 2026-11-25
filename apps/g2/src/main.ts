import {
  CreateStartUpPageContainer,
  OsEventTypeList,
  TextContainerProperty,
  waitForEvenAppBridge,
  type EvenHubEvent,
} from '@evenrealities/even_hub_sdk'
import { probeHits } from './probe.ts'

const probe = new URLSearchParams(window.location.search).get('probe') === '1'
const exitMode = 1
const status = document.querySelector<HTMLElement>('#status')

function setStatus(text: string): void {
  if (status) status.textContent = text
}

const bridge = await waitForEvenAppBridge()

if (probe) {
  console.log('[clearsight] probe-env ' + JSON.stringify({ eventSource: typeof EventSource }))
  const marker = 'ok'
  const key = 'clearsight.probe.marker'
  const existing = await bridge.getLocalStorage(key)
  console.log('[clearsight] probe-storage ' + JSON.stringify({ phase: 'read', survived: existing === marker }))
  await bridge.setLocalStorage(key, marker)
  const again = await bridge.getLocalStorage(key)
  console.log('[clearsight] probe-storage ' + JSON.stringify({ phase: 'write', roundTrip: again === marker }))
}

const header = new TextContainerProperty({
  xPosition: 0,
  yPosition: 0,
  width: 576,
  height: 40,
  borderWidth: 0,
  paddingLength: 4,
  containerID: 1,
  containerName: 'header',
  content: 'CLEARSIGHT',
  textColor: 4,
  isEventCapture: 0,
})

const body = new TextContainerProperty({
  xPosition: 0,
  yPosition: 44,
  width: 576,
  height: 200,
  borderWidth: 0,
  paddingLength: 4,
  containerID: 2,
  containerName: 'body',
  content: 'Walking skeleton',
  textColor: 3,
  isEventCapture: 1,
})

const hint = new TextContainerProperty({
  xPosition: 0,
  yPosition: 252,
  width: 576,
  height: 36,
  borderWidth: 0,
  paddingLength: 4,
  containerID: 3,
  containerName: 'hint',
  content: 'Double press: exit',
  textColor: 2,
  isEventCapture: 0,
})

const result = await bridge.createStartUpPageContainer(new CreateStartUpPageContainer({
  containerTotalNum: 3,
  textObject: [header, body, hint],
}))

if (result !== 0) {
  console.error('[clearsight] createStartUpPageContainer failed', result)
  setStatus('The glasses page failed to start.')
} else {
  console.log('[clearsight] ready')
  setStatus('Bridge ready. Header on the glasses: CLEARSIGHT.')
}

bridge.onEvenHubEvent((event: EvenHubEvent) => {
  if (probe) {
    const hits = probeHits(event)
    if (hits.length === 0) {
      console.log('[clearsight] probe ' + JSON.stringify({ field: null, type: null, source: null }))
    } else {
      for (const hit of hits) {
        console.log('[clearsight] probe ' + JSON.stringify(hit))
      }
    }
  }
  const type = event.textEvent?.eventType ?? event.listEvent?.eventType ?? event.sysEvent?.eventType
  if (type === OsEventTypeList.DOUBLE_CLICK_EVENT) {
    void bridge.shutDownPageContainer(exitMode)
  }
})
