import {
  EventSourceType,
  OsEventTypeList,
  type EvenHubEvent,
  type List_ItemEvent,
  type Sys_ItemEvent,
  type Text_ItemEvent,
} from '@evenrealities/even_hub_sdk'

export type ProbeHit = {
  field: 'textEvent' | 'listEvent' | 'sysEvent' | 'audioEvent' | 'menuItemClickEvent'
  type: string | null
  typeValue: number | null
  source: string | null
  sourceValue: number | null
}

export function probeHits(event: EvenHubEvent): ProbeHit[] {
  const hits: ProbeHit[] = []
  if (event.textEvent) hits.push({ field: 'textEvent', ...typed(event.textEvent), ...sourced(undefined) })
  if (event.listEvent) hits.push({ field: 'listEvent', ...typed(event.listEvent), ...sourced(undefined) })
  if (event.sysEvent) hits.push({ field: 'sysEvent', ...typed(event.sysEvent), ...sourced(event.sysEvent.eventSource) })
  if (event.audioEvent) {
    hits.push({
      field: 'audioEvent',
      type: null,
      typeValue: null,
      source: event.audioEvent.source,
      sourceValue: null,
    })
  }
  if (event.menuItemClickEvent) {
    hits.push({
      field: 'menuItemClickEvent',
      type: 'MENU_ITEM_CLICK',
      typeValue: event.menuItemClickEvent.itemID ?? null,
      source: null,
      sourceValue: null,
    })
  }
  return hits
}

function typed(event: Text_ItemEvent | List_ItemEvent | Sys_ItemEvent): { type: string | null; typeValue: number | null } {
  const eventType = event.eventType
  if (eventType === undefined) return { type: null, typeValue: null }
  const name = OsEventTypeList[eventType]
  return { type: typeof name === 'string' ? name : null, typeValue: eventType }
}

function sourced(eventSource: EventSourceType | undefined): { source: string | null; sourceValue: number | null } {
  if (eventSource === undefined) return { source: null, sourceValue: null }
  const name = EventSourceType[eventSource]
  return { source: typeof name === 'string' ? name : null, sourceValue: eventSource }
}
