#!/usr/bin/env node
// Captures the six scenario screens from the Even Hub simulator framebuffer.
// Requires the API, the G2 dev server, and xvfb.
import { spawn } from 'node:child_process'
import { mkdir, writeFile } from 'node:fs/promises'
import { setTimeout as delay } from 'node:timers/promises'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..')
const outDir = path.join(root, 'docs/screens')
const api = (process.env.CLEARSIGHT_API ?? 'http://127.0.0.1:18081').replace(/\/$/, '')
const port = Number(process.env.CLEARSIGHT_AUTOMATION_PORT ?? '9899')
const base = `http://127.0.0.1:${port}`
const appUrl = `${process.env.CLEARSIGHT_APP_URL ?? 'http://127.0.0.1:43123'}/?api=${encodeURIComponent(api)}&capture=1`

const shots = [
  ['buyer-says-paid', 'S3', 's3-buyer-says-paid.png'],
  ['name-mismatch', 'S4', 's4-name-mismatch.png'],
  ['legit-payment', 'S8', 's8-legit.png'],
  ['close-match', 'S7', 's7-close-match.png'],
  ['short-payment', 'S5', 's5-short.png'],
  ['reused-payment', 'S6', 's6-reused.png'],
]

function startSimulator() {
  const child = spawn(
    'xvfb-run',
    ['-a', 'npx', '--yes', '@evenrealities/evenhub-simulator@0.9.5', appUrl, '--automation-port', String(port), '--no-glow'],
    { detached: true, stdio: ['ignore', 'pipe', 'pipe'] },
  )
  child.stdout.on('data', () => {})
  child.stderr.on('data', () => {})
  return child
}

function stopSimulator(child) {
  if (!child || child.pid == null) return
  try {
    process.kill(-child.pid, 'SIGTERM')
  } catch {
    child.kill('SIGTERM')
  }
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

async function consoleSince(sinceId) {
  const res = await fetch(`${base}/api/console?since_id=${sinceId}`)
  if (!res.ok) throw new Error('console ' + res.status)
  return res.json()
}

const sim = startSimulator()
try {
  await waitFor(async () => {
    const res = await fetch(`${base}/api/ping`)
    return res.ok
  }, 30000, 'simulator ping')

  let sinceId = 0
  const code = await waitFor(async () => {
    const page = await consoleSince(sinceId)
    for (const entry of page.entries ?? []) {
      sinceId = Math.max(sinceId, entry.id ?? 0)
      const message = String(entry.message ?? '')
      const marker = '[clearsight] pair-code '
      const at = message.indexOf(marker)
      if (at >= 0) return message.slice(at + marker.length).trim().slice(0, 6)
    }
    return false
  }, 20000, 'pair code')

  const created = await fetch(api + '/api/v1/sandboxes', { method: 'POST' })
  if (!created.ok) throw new Error('sandbox ' + created.status)
  const sandbox = await created.json()
  const headers = { Authorization: 'Bearer ' + sandbox.sandboxToken, 'Content-Type': 'application/json' }
  const paired = await fetch(api + '/api/v1/sandboxes/' + sandbox.sandboxId + '/pair', {
    method: 'POST',
    headers,
    body: JSON.stringify({ code }),
  })
  if (!paired.ok) throw new Error('pair ' + paired.status + ' ' + (await paired.text()))

  await mkdir(outDir, { recursive: true })
  for (const [name, screen, file] of shots) {
    const response = await fetch(api + '/api/v1/sandboxes/' + sandbox.sandboxId + '/scenarios/' + name, {
      method: 'POST',
      headers,
    })
    if (response.status !== 202) throw new Error(name + ' ' + response.status + ' ' + (await response.text()))
    await waitFor(async () => {
      const page = await consoleSince(sinceId)
      for (const entry of page.entries ?? []) {
        sinceId = Math.max(sinceId, entry.id ?? 0)
        if (String(entry.message ?? '').includes('[clearsight] SCREEN ' + screen + ' ')) return true
      }
      return false
    }, 8000, 'SCREEN ' + screen)
    await delay(400)
    const png = await fetch(`${base}/api/screenshot/glasses`)
    if (!png.ok) throw new Error('screenshot ' + png.status)
    const bytes = Buffer.from(await png.arrayBuffer())
    await writeFile(path.join(outDir, file), bytes)
    console.log(file + ' ' + bytes.length)
  }
  console.log('screens saved')
} finally {
  stopSimulator(sim)
}
