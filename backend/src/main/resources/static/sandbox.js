const scenarios = [
  ['buyer-says-paid', '1. Buyer says paid', 'S3'],
  ['name-mismatch', '2. Name mismatch', 'S4'],
  ['legit-payment', '3. Legit payment', 'S8'],
  ['close-match', '4. Close match', 'S7'],
  ['short-payment', '5. Short payment', 'S5'],
  ['reused-payment', '6. Reused payment', 'S6'],
]

const message = document.querySelector('#message')
const sandboxLine = document.querySelector('#sandbox-line')
const pairLine = document.querySelector('#pair-line')
const orderList = document.querySelector('#orders')
const scenarioList = document.querySelector('#scenarios')
let sandbox = null
let completed = 0
let busy = false

function say(text) {
  message.textContent = text
}

function authHeaders() {
  return {
    Authorization: 'Bearer ' + sandbox.sandboxToken,
    'Content-Type': 'application/json',
  }
}

function renderScenarios() {
  scenarioList.textContent = ''
  scenarios.forEach((item, index) => {
    const row = document.createElement('li')
    const label = document.createElement('span')
    label.textContent = item[1] + '  ' + item[2]
    const button = document.createElement('button')
    button.type = 'button'
    button.textContent = index < completed ? 'Done' : 'Run'
    button.disabled = busy || sandbox == null || index !== completed
    button.addEventListener('click', () => runScenario(item[0]))
    row.append(label, button)
    scenarioList.append(row)
  })
}

function renderOrders(orders) {
  orderList.textContent = ''
  for (const order of orders) {
    const card = document.createElement('article')
    card.className = 'order'
    const title = document.createElement('strong')
    title.textContent = 'Order ' + order.last4 + '  ' + (order.screen || '')
    const buyer = document.createElement('span')
    buyer.textContent = order.buyer || ''
    const amount = document.createElement('span')
    amount.className = 'screen'
    amount.textContent = (order.amountNgn || '') + '  ' + (order.state || '')
    card.append(title, buyer, amount)
    if (order.state === 'RELEASED') {
      const link = document.createElement('button')
      link.type = 'button'
      link.textContent = 'Download evidence'
      link.addEventListener('click', () => downloadEvidence(order.orderId, order.last4))
      card.append(link)
    }
    orderList.append(card)
  }
}

async function refresh() {
  const response = await fetch('/api/v1/sandboxes/' + sandbox.sandboxId + '/state', { headers: authHeaders() })
  if (!response.ok) {
    say('The sandbox state could not be read.')
    return
  }
  const body = await response.json()
  renderOrders(body.orders || [])
}

async function createSandbox() {
  const response = await fetch('/api/v1/sandboxes', { method: 'POST' })
  if (!response.ok) {
    say('A sandbox could not be created.')
    return
  }
  sandbox = await response.json()
  completed = 0
  sandboxLine.textContent = 'Sandbox ' + sandbox.sandboxId
  pairLine.textContent = ''
  say('Sandbox ready. Enter the code from the glasses.')
  renderScenarios()
  await refresh()
}

async function pair(event) {
  event.preventDefault()
  if (!sandbox) {
    say('Create a sandbox first.')
    return
  }
  const code = document.querySelector('#pair-code').value
  const response = await fetch('/api/v1/sandboxes/' + sandbox.sandboxId + '/pair', {
    method: 'POST',
    headers: authHeaders(),
    body: JSON.stringify({ code }),
  })
  pairLine.textContent = response.ok ? 'Glasses paired.' : 'That code was not accepted.'
}

async function runScenario(name) {
  busy = true
  renderScenarios()
  say('Running ' + name + '.')
  const response = await fetch('/api/v1/sandboxes/' + sandbox.sandboxId + '/scenarios/' + name, {
    method: 'POST',
    headers: authHeaders(),
  })
  const body = await response.json().catch(() => ({}))
  busy = false
  if (response.status === 202) {
    completed += 1
    say(name + ' reached ' + (body.screen || 'the next screen') + '.')
  } else {
    say(body.title || 'The scenario did not run.')
  }
  renderScenarios()
  await refresh()
}

async function downloadEvidence(orderId, last4) {
  const response = await fetch('/api/v1/sandboxes/' + sandbox.sandboxId + '/orders/' + orderId + '/evidence.zip', {
    headers: authHeaders(),
  })
  if (!response.ok) {
    say('Evidence is not ready.')
    return
  }
  const blob = await response.blob()
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = 'evidence-' + last4 + '.zip'
  anchor.textContent = 'evidence'
  anchor.click()
  URL.revokeObjectURL(url)
}

document.querySelector('#create').addEventListener('click', () => {
  void createSandbox()
})
document.querySelector('#pair-form').addEventListener('submit', (event) => {
  void pair(event)
})
renderScenarios()
