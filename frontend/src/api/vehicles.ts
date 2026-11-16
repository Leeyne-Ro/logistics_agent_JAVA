import { sessionRequest } from './session'

export interface VehicleValues {
  plateNumber: string
  capacityWeightKg: number
  capacityVolumeM3: number
  remark: string | null
}

export interface Vehicle extends VehicleValues {
  id: number
  displayCode: string
  warehouseId: number
  warehouseName: string | null
  enabled: boolean
  version: number
}

export function listVehicles(
  {
    page,
    keyword,
    enabled,
    warehouseId,
  }: {
    page: number
    keyword: string
    enabled?: boolean
    warehouseId?: number
  },
  signal: AbortSignal,
) {
  const params = new URLSearchParams({ page: String(page), size: '15' })
  if (keyword) params.set('plateNumber', keyword)
  if (enabled !== undefined) params.set('enabled', String(enabled))
  if (warehouseId !== undefined) params.set('warehouseId', String(warehouseId))
  return sessionRequest<{ records: Vehicle[]; total: number; page: number; totalPages: number }>(
    `/vehicles?${params}`,
    { signal },
  )
}

export function createVehicle(body: VehicleValues & { warehouseId?: number }) {
  return sessionRequest<Vehicle>('/vehicles', { method: 'POST', body })
}

export function updateVehicle(vehicle: Vehicle, values: VehicleValues) {
  return sessionRequest<Vehicle>(`/vehicles/${vehicle.id}`, {
    method: 'PUT',
    body: { ...values, version: vehicle.version },
  })
}

export function setVehicleEnabled(vehicle: Vehicle, enabled: boolean) {
  return sessionRequest<Vehicle>(`/vehicles/${vehicle.id}/status`, {
    method: 'PATCH',
    body: { enabled, version: vehicle.version },
  })
}
