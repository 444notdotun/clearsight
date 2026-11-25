#!/usr/bin/env node
// Runs the six sandbox scenarios in page order against a Clearsight API.
// Usage: node tools/e2e/scenarios.mjs http://127.0.0.1:18080

const base = (process.argv[2] ?? 'http://127.0.0.1:18080').replace(/\/$/, '')
const names = [
  ['buyer-says-paid', 'S3'],
  ['name-mismatch', 'S4'],
  ['legit-payment', 'S8'],
  ['close-match', 'S7'],
  ['short-payment', 'S5'],
  ['reused-payment', 'S6'],
]

const created = await fetch(base + '/api/v1/sandboxes', { method: 'POST' })
if (!created.ok) {
  throw new Error('create sandbox ' + created.status)
}
const sandbox = await created.json()
const headers = {
  Authorization: 'Bearer ' + sandbox.sandboxToken,
  'Content-Type': 'application/json',
}

const deadline = Date.now() + 8000
let ready = false
while (Date.now() < deadline) {
  const state = await fetch(base + '/api/v1/sandboxes/' + sandbox.sandboxId + '/state', { headers })
  const body = await state.json()
  if ((body.orders ?? []).some((order) => order.orderId.endsWith('4821'))) {
    ready = true
    break
  }
  await new Promise((resolve) => setTimeout(resolve, 100))
}
if (!ready) throw new Error('orders were not projected')

for (const [name, screen] of names) {
  const started = Date.now()
  const response = await fetch(base + '/api/v1/sandboxes/' + sandbox.sandboxId + '/scenarios/' + name, {
    method: 'POST',
    headers,
  })
  const body = await response.json()
  const elapsed = Date.now() - started
  if (response.status !== 202 || body.screen !== screen || elapsed >= 5000) {
    throw new Error(name + ' -> ' + response.status + ' ' + JSON.stringify(body) + ' in ' + elapsed + 'ms')
  }
  console.log(name + ' ' + body.screen + ' ' + elapsed + 'ms')
}

const evidence = await fetch(
  base + '/api/v1/sandboxes/' + sandbox.sandboxId + '/orders/1900000000000004790/evidence.zip',
  { headers },
)
if (!evidence.ok) throw new Error('evidence ' + evidence.status)
console.log('evidence ' + (await evidence.arrayBuffer()).byteLength + ' bytes')
console.log('e2e ok ' + sandbox.sandboxId)
