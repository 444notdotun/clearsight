#!/usr/bin/env node
// Drives the G2 app in ?probe=1 against evenhub-simulator 0.9.5 and records A2–A6.
import { spawn } from 'node:child_process'
import { readFile, writeFile } from 'node:fs/promises'
import { setTimeout as delay } from 'node:timers/promises'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..')
const decisionsPath = path.join(root, 'docs', 'DECISIONS.md')
const port = Number(process.env.CLEARSIGHT_AUTOMATION_PORT ?? '9898')
const base = `http://127.0.0.1:${port}`
const appUrl = withProbe(process.env.CLEARSIGHT_APP_URL ?? 'http://127.0.0.1:43123/?probe=1')

const ACTIONS = [
  ['click', 'CLICK'],
  ['up', 'SWIPE_UP'],
  ['down', 'SWIPE_DOWN'],
  ['long_press', 'LONG_PRESS_START'],
  ['long_press_release', 'LONG_PRESS_END'],
  ['double_click', 'DOUBLE_CLICK'],
]

function withProbe(raw) {
  const url = new URL(raw)
  url.searchParams.set('probe', '1')
  return url.toString()
}

function startSimulator() {
  const args = [
    '-a',
    'npx',
    '--yes',
    '@evenrealities/evenhub-simulator@0.9.5',
    appUrl,
    '--automation-port',
    String(port),
    '--no-glow',
  ]
  const child = spawn('xvfb-run', args, {
    detached: true,
    stdio: ['ignore', 'pipe', 'pipe'],
  })
  const stderr = []
  const stdout = []
  const take = (bucket, chunk) => {
    bucket.push(String(chunk))
    if (bucket.length > 40) bucket.shift()
  }
  child.stdout.on('data', (chunk) => take(stdout, chunk))
  child.stderr.on('data', (chunk) => take(stderr, chunk))
  return {
    child,
    logs() {
      return (stderr.join('') + stdout.join('')).slice(-2000)
    },
  }
}

function stopSimulator(child) {
  if (!child || child.killed || child.pid == null) return
  try {
    process.kill(-child.pid, 'SIGTERM')
  } catch {
    try {
      child.kill('SIGTERM')
    } catch {
      // already gone
    }
  }
}

async function ping() {
  const res = await fetch(`${base}/api/ping`)
  const text = await res.text()
  return res.ok && text.includes('pong')
}

async function consoleSince(sinceId) {
  const res = await fetch(`${base}/api/console?since_id=${sinceId}`)
  if (!res.ok) throw new Error(`console ${res.status}`)
  return res.json()
}

async function waitFor(predicate, timeoutMs, label) {
  const deadline = Date.now() + timeoutMs
  let last = ''
  while (Date.now() < deadline) {
    try {
      const value = await predicate()
      if (value) return value
    } catch (error) {
      last = error instanceof Error ? error.message : String(error)
    }
    await delay(400)
  }
  throw new Error(`timed out waiting for ${label}${last ? ` (${last})` : ''}`)
}

async function waitReady(timeoutMs) {
  let sinceId = 0
  const entries = []
  await waitFor(async () => {
    if (!(await ping())) return false
    const page = await consoleSince(sinceId)
    for (const entry of page.entries ?? []) {
      sinceId = Math.max(sinceId, entry.id ?? 0)
      entries.push(entry)
      if (String(entry.message ?? '').includes('[clearsight] ready')) return { sinceId, entries }
    }
    return false
  }, timeoutMs, '[clearsight] ready')
  return { sinceId, entries }
}

async function sendAction(action) {
  const res = await fetch(`${base}/api/input`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ action }),
  })
  if (!res.ok) {
    const text = await res.text()
    throw new Error(`${action} -> ${res.status} ${text.slice(0, 200)}`)
  }
}

function probeMessages(entries) {
  return entries
    .map((entry) => String(entry.message ?? ''))
    .filter((message) => message.includes('[clearsight] probe'))
}

async function collectAfter(sinceId, action) {
  await sendAction(action)
  const found = []
  const deadline = Date.now() + 4000
  let cursor = sinceId
  while (Date.now() < deadline) {
    const page = await consoleSince(cursor)
    for (const entry of page.entries ?? []) {
      cursor = Math.max(cursor, entry.id ?? 0)
      const message = String(entry.message ?? '')
      if (message.includes('[clearsight] probe ')) found.push(message)
    }
    if (found.length > 0) break
    await delay(250)
  }
  return { sinceId: cursor, messages: found }
}

function parseHit(message) {
  const index = message.indexOf('[clearsight] probe ')
  if (index < 0) return null
  const json = message.slice(index + '[clearsight] probe '.length).trim()
  try {
    return JSON.parse(json)
  } catch {
    return null
  }
}

function cell(value) {
  if (value === null || value === undefined || value === '') return 'null'
  return String(value).replaceAll('|', '/')
}

function section(markdown) {
  return `<!-- probe:begin -->\n${markdown.trim()}\n<!-- probe:end -->`
}

async function writeFindings(markdown) {
  const current = await readFile(decisionsPath, 'utf8')
  const next = current.replace(/<!-- probe:begin -->[\s\S]*?<!-- probe:end -->/, section(markdown))
  if (next === current) {
    throw new Error('docs/DECISIONS.md is missing the probe markers')
  }
  await writeFile(decisionsPath, next)
}

function couldNot(reason) {
  const rows = ACTIONS.map(([, name]) => `| ${name} | could not verify | could not verify | could not verify |`).join('\n')
  return `
Ran \`tools/sim-e2e/probe.mjs\` against \`@evenrealities/evenhub-simulator@0.9.5\`.

| Assumption | Finding |
| --- | --- |
| A2 EventSource in the WebView | could not verify, ${reason} |
| A3 Whether the naira glyph exists in the glasses font | could not verify, ${reason} |
| A4 Lines of 30 characters fit the 576 px body without wrapping | could not verify, ${reason} |
| A5 The simulator runs headless under xvfb-run | could not verify, ${reason} |
| A6 setLocalStorage persists across restarts | could not verify, ${reason} |

| Action | Field | Type | Source |
| --- | --- | --- | --- |
${rows}
`.trim()
}

async function main() {
  let sim
  try {
    const health = await fetch(appUrl)
    if (!health.ok) throw new Error(`app URL returned ${health.status}`)
  } catch (error) {
    const reason = `the G2 dev server was not reachable (${error instanceof Error ? error.message : error})`
    await writeFindings(couldNot(reason))
    console.error(reason)
    process.exitCode = 2
    return
  }

  sim = startSimulator()
  let boot
  try {
    boot = await waitReady(120000)
  } catch (error) {
    const reason = `the simulator did not become ready (${error instanceof Error ? error.message : error}). ${sim.logs()}`.replace(/\s+/g, ' ').slice(0, 500)
    stopSimulator(sim.child)
    await writeFindings(couldNot(reason))
    console.error(reason)
    process.exitCode = 2
    return
  }

  try {
    const table = []
    let sinceId = boot.sinceId
    const bootText = boot.entries.map((entry) => String(entry.message ?? '')).join('\n')
    for (const [action, name] of ACTIONS) {
      const collected = await collectAfter(sinceId, action)
      sinceId = collected.sinceId
      const hit = collected.messages.map(parseHit).find((item) => item && 'field' in item) ?? null
      table.push({
        name,
        field: hit ? cell(hit.field) : 'could not verify',
        type: hit ? cell(hit.type) : 'could not verify',
        source: hit ? cell(hit.source) : 'could not verify',
      })
    }

    const env = [...bootText.matchAll(/\[clearsight\] probe-env (\{.*\})/g)].map((match) => {
      try {
        return JSON.parse(match[1])
      } catch {
        return null
      }
    }).find(Boolean)
    const storage = [...bootText.matchAll(/\[clearsight\] probe-storage (\{.*\})/g)].map((match) => {
      try {
        return JSON.parse(match[1])
      } catch {
        return null
      }
    }).filter(Boolean)

    stopSimulator(sim.child)
    await delay(1000)
    sim = startSimulator()
    let survived = null
    try {
      const second = await waitReady(90000)
      const text = second.entries.map((entry) => String(entry.message ?? '')).join('\n')
      const reads = [...text.matchAll(/\[clearsight\] probe-storage (\{.*\})/g)].map((match) => JSON.parse(match[1]))
      const read = reads.find((item) => item.phase === 'read')
      survived = read ? Boolean(read.survived) : null
    } catch (error) {
      survived = `could not verify, restart failed (${error instanceof Error ? error.message : error})`
    }

    const a2 = env
      ? `simulator WebView typeof EventSource is ${env.eventSource}`
      : 'could not verify, probe-env was not logged'
    const a6 = survived === true
      ? 'the marker survived a simulator restart'
      : survived === false
        ? 'in-session round trip succeeded; the marker did not survive a simulator restart'
        : typeof survived === 'string'
          ? survived
          : 'could not verify, no storage read on restart'
    const roundTrip = storage.find((item) => item.phase === 'write')
    const a6detail = roundTrip ? `${a6}. In-session roundTrip=${Boolean(roundTrip.roundTrip)}.` : a6

    const rows = table.map((row) => `| ${row.name} | ${row.field} | ${row.type} | ${row.source} |`).join('\n')
    const markdown = `
Ran \`tools/sim-e2e/probe.mjs\` against \`@evenrealities/evenhub-simulator@0.9.5\` with the app at \`${appUrl}\` under \`xvfb-run\`.

| Assumption | Finding |
| --- | --- |
| A2 EventSource in the WebView | ${a2} |
| A3 Whether the naira glyph exists in the glasses font | could not verify, the simulator does not report firmware-font glyph drops. Screens use NGN and ASCII. |
| A4 Lines of 30 characters fit the 576 px body without wrapping | could not verify, the simulator font is not the glasses firmware font and this run did not measure wrapping. |
| A5 The simulator runs headless under xvfb-run | verified here: the simulator answered /api/ping under xvfb-run. CI does not run the simulator. |
| A6 setLocalStorage persists across restarts | ${a6detail} |

| Action | Field | Type | Source |
| --- | --- | --- | --- |
${rows}
`.trim()
    await writeFindings(markdown)
    console.log(markdown)
  } catch (error) {
    const reason = `the probe failed after boot (${error instanceof Error ? error.message : error})`.slice(0, 500)
    await writeFindings(couldNot(reason))
    console.error(reason)
    process.exitCode = 2
  } finally {
    if (sim) stopSimulator(sim.child)
  }
}

main().catch(async (error) => {
  console.error(error)
  process.exitCode = 1
})
