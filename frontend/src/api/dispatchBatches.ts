import { sessionRequest } from './session'
import type { PlanningRoute, RouteMapData, RouteStatus } from './planningJobs'
import type { DeliveryTask } from './tasks'

export const batchStatuses = {
  pending_departure: { label: '待出发', color: 'warning' },
  delivering: { label: '配送中', color: 'info' },
  completed: { label: '已完成', color: 'success' },
} as const
export type BatchStatus = keyof typeof batchStatuses

export interface DispatchBatch {
  id: number
  batchNo: string
  warehouseId: number
  warehouseName: string | null
  businessDate: string
  plannedDepartureAt: string
  routeCount: number
  taskCount: number
  status: BatchStatus
  adoptedByName: string | null
  adoptedAt: string
}

export interface BatchQuery {
  page: number
  size?: number
  warehouseId?: number
  businessDate?: string
  status?: BatchStatus
}

// Snapshot fields are decoded JSON objects in the read API, never live resource lookups.
export interface BatchRoute {
  id: number
  status: RouteStatus
  vehicleId: number
  driverId: number
  plannedReturnAt: string
  distanceM: number
  totalWeightKg: number
  totalVolumeM3: number
  resourceSnapshot: {
    vehicle: { plateNumber: string }
    driver: { name: string }
  }
  stops: {
    taskId: number
    sequenceNo: number
    taskSnapshot: DeliveryTask
    arrivalAt: string
    serviceStartAt: string
    departureAt: string
  }[]
}

export interface BatchDetail extends DispatchBatch {
  warehouseSnapshot: { name: string; address: string; longitude: number; latitude: number }
  routes: BatchRoute[]
}

export function listDispatchBatches(query: BatchQuery, signal: AbortSignal) {
  const params = new URLSearchParams({ page: String(query.page), size: String(query.size ?? 15) })
  if (query.warehouseId !== undefined) params.set('warehouseId', String(query.warehouseId))
  if (query.businessDate) params.set('businessDate', query.businessDate)
  if (query.status) params.set('status', query.status)
  return sessionRequest<{
    records: DispatchBatch[]
    page: number
    size: number
    total: number
    totalPages: number
  }>(`/dispatch-batches?${params}`, { signal })
}

export function getDispatchBatch(batchId: number, signal: AbortSignal) {
  return sessionRequest<BatchDetail>(`/dispatch-batches/${batchId}`, { signal })
}

export function getDispatchBatchMapData(batchId: number, signal: AbortSignal) {
  return sessionRequest<RouteMapData>(`/dispatch-batches/${batchId}/map-data`, { signal })
}

export function batchRouteForDisplay(route: BatchRoute): PlanningRoute {
  return {
    status: route.status,
    vehicleId: route.vehicleId,
    vehiclePlateNumber: route.resourceSnapshot.vehicle.plateNumber,
    driverId: route.driverId,
    driverName: route.resourceSnapshot.driver.name,
    returnAt: route.plannedReturnAt,
    distanceMeters: route.distanceM,
    totalWeightKg: route.totalWeightKg,
    totalVolumeM3: route.totalVolumeM3,
    stops: [...route.stops]
      .sort((a, b) => a.sequenceNo - b.sequenceNo)
      .map((stop) => ({
        ...stop,
        taskDisplayCode: stop.taskSnapshot.displayCode,
      })),
  }
}
