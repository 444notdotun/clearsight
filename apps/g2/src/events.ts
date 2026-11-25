export type HubEvent = {
  textEvent?: { eventType?: number | null }
  listEvent?: { eventType?: number | null }
  sysEvent?: { eventType?: number | null }
}

export type Action = 'CLICK' | 'DOUBLE_CLICK' | 'SWIPE_UP' | 'SWIPE_DOWN' | 'LONG_PRESS_START' | 'LONG_PRESS_END'

const CLICK = 0
const SCROLL_TOP = 1
const SCROLL_BOTTOM = 2
const DOUBLE_CLICK = 3
const LONG_PRESS = 9
const LONG_PRESS_RELEASE = 10

function fields(event: HubEvent): Array<{ eventType?: number | null } | undefined> {
  return [event.textEvent, event.listEvent, event.sysEvent]
}

/**
 * One physical gesture becomes one action. Click arrives as a sys event whose
 * type is null because the SDK turns CLICK_EVENT 0 into undefined. Swipes arrive
 * on the capturing text container. Long press start and release are read from
 * text, list, and sys events and collapsed to a single action.
 */
export function classify(event: HubEvent): Action | null {
  const present = fields(event)
  if (present.some((field) => field?.eventType === DOUBLE_CLICK)) return 'DOUBLE_CLICK'
  if (present.some((field) => field?.eventType === LONG_PRESS)) return 'LONG_PRESS_START'
  if (present.some((field) => field?.eventType === LONG_PRESS_RELEASE)) return 'LONG_PRESS_END'
  if (present.some((field) => field?.eventType === SCROLL_TOP)) return 'SWIPE_UP'
  if (present.some((field) => field?.eventType === SCROLL_BOTTOM)) return 'SWIPE_DOWN'
  if (present.some((field) => field?.eventType === CLICK)) return 'CLICK'
  if (event.sysEvent && (event.sysEvent.eventType === undefined || event.sysEvent.eventType === null)) {
    return 'CLICK'
  }
  return null
}

export class Dedupe {
  private last: { action: Action; at: number } | null = null
  private readonly windowMs: number

  constructor(windowMs = 400) {
    this.windowMs = windowMs
  }

  accept(action: Action, at: number): boolean {
    if (this.last && this.last.action === action && at - this.last.at < this.windowMs) {
      return false
    }
    this.last = { action, at }
    return true
  }
}
