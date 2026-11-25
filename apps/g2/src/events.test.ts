import assert from 'node:assert/strict'
import { test } from 'node:test'

import { classify, Dedupe } from './events.ts'
import { PollHealth } from './gestures.ts'
import { holdScreen, offlineScreen, pairScreen, withinLayout } from './layout.ts'

test('click is a sys event with a null type', () => {
  assert.equal(classify({ sysEvent: { eventType: null } }), 'CLICK')
  assert.equal(classify({ sysEvent: {} }), 'CLICK')
  assert.equal(classify({ sysEvent: { eventType: 0 } }), 'CLICK')
})

test('swipes arrive on the text container', () => {
  assert.equal(classify({ textEvent: { eventType: 1 } }), 'SWIPE_UP')
  assert.equal(classify({ textEvent: { eventType: 2 } }), 'SWIPE_DOWN')
})

test('long press is read from text, list, and sys and collapsed', () => {
  assert.equal(classify({ sysEvent: { eventType: 9 } }), 'LONG_PRESS_START')
  assert.equal(classify({ textEvent: { eventType: 9 } }), 'LONG_PRESS_START')
  assert.equal(classify({ listEvent: { eventType: 10 } }), 'LONG_PRESS_END')
  assert.equal(
    classify({ textEvent: { eventType: 9 }, listEvent: { eventType: 9 }, sysEvent: { eventType: 9 } }),
    'LONG_PRESS_START',
  )
})

test('double click is cancel or exit, not a confirm', () => {
  assert.equal(classify({ sysEvent: { eventType: 3 } }), 'DOUBLE_CLICK')
  assert.equal(classify({ textEvent: { eventType: 3 } }), 'DOUBLE_CLICK')
})

test('duplicate events inside the window are dropped', () => {
  const dedupe = new Dedupe(400)
  assert.equal(dedupe.accept('LONG_PRESS_START', 1_000), true)
  assert.equal(dedupe.accept('LONG_PRESS_START', 1_200), false)
  assert.equal(dedupe.accept('LONG_PRESS_END', 1_250), true)
  assert.equal(dedupe.accept('CLICK', 2_000), true)
  assert.equal(dedupe.accept('CLICK', 2_500), true)
})

test('three failed polls lock release until one succeeds', () => {
  const health = new PollHealth()
  health.record(false)
  health.record(false)
  assert.equal(health.offline, false)
  assert.equal(health.allowsRelease(), true)
  health.record(false)
  assert.equal(health.offline, true)
  assert.equal(health.allowsRelease(), false)
  health.record(true)
  assert.equal(health.allowsRelease(), true)
})

test('local screens stay inside 29 characters and use the pairing code', () => {
  const pair = pairScreen('482913')
  assert.equal(pair.body.includes('482 913'), true)
  assert.equal(withinLayout(pair), true)
  assert.equal(withinLayout(offlineScreen()), true)
  assert.equal(withinLayout(holdScreen()), true)
  assert.equal(pair.header.includes('₦'), false)
})
