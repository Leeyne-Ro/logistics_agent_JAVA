import { sessionRequest } from './session'
import type { PageResponse } from './pagination'

interface StoreQuery {
  page: number
  keyword: string
  enabled?: boolean
}

export interface StoreValues {
  name: string
  address: string
  longitude: number
  latitude: number
  defaultReceiveStart: string | null
  defaultReceiveEnd: string | null
  defaultServiceDurationSeconds: number | null
  remark: string | null
}

export interface Store extends StoreValues {
  id: number
  displayCode: string
  enabled: boolean
  version: number
}

export function listStores({ page, keyword, enabled }: StoreQuery, signal: AbortSignal) {
  const params = new URLSearchParams({ page: String(page), size: '15' })
  if (keyword) params.set('name', keyword)
  if (enabled !== undefined) params.set('enabled', String(enabled))
  return sessionRequest<PageResponse<Store>>(`/stores?${params}`, { signal })
}

export function createStore(body: StoreValues) {
  return sessionRequest<Store>('/stores', { method: 'POST', body })
}

export function updateStore(store: Store, values: StoreValues) {
  return sessionRequest<Store>(`/stores/${store.id}`, {
    method: 'PUT',
    body: { ...values, version: store.version },
  })
}

export function setStoreEnabled(store: Store, enabled: boolean) {
  return sessionRequest<Store>(`/stores/${store.id}/status`, {
    method: 'PATCH',
    body: { enabled, version: store.version },
  })
}
