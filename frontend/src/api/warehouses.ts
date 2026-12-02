import { sessionRequest } from './session'
import { fetchAllPages, type PageResponse } from './pagination'

export interface WarehouseValues {
  name: string
  address: string
  longitude: number
  latitude: number
  remark: string | null
}

export interface Warehouse extends WarehouseValues {
  id: number
  displayCode: string
  enabled: boolean
  version: number
}

interface WarehouseQuery {
  page?: number
  size?: number
  name?: string
  enabled?: boolean
}

export function listWarehouses(
  { page = 1, size = 3, name, enabled }: WarehouseQuery,
  signal: AbortSignal,
) {
  const params = new URLSearchParams({ page: String(page), size: String(size) })
  if (name) params.set('name', name)
  if (enabled !== undefined) params.set('enabled', String(enabled))
  return sessionRequest<PageResponse<Warehouse>>(`/warehouses?${params}`, { signal })
}

export function createWarehouse(body: WarehouseValues) {
  return sessionRequest<Warehouse>('/warehouses', { method: 'POST', body })
}

export function listAllWarehouses(signal: AbortSignal) {
  return fetchAllPages((page) => listWarehouses({ page, size: 100 }, signal))
}

export function updateWarehouse(id: number, version: number, values: WarehouseValues) {
  return sessionRequest<Warehouse>(`/warehouses/${id}`, {
    method: 'PUT',
    body: { ...values, version },
  })
}

export function updateWarehouseStatus(id: number, version: number, enabled: boolean) {
  return sessionRequest<Warehouse>(`/warehouses/${id}/status`, {
    method: 'PATCH',
    body: { enabled, version },
  })
}
