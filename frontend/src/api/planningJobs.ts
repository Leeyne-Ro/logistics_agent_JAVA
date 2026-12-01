import { sessionRequest } from './session'
import { ApiError } from './client'
import type { DeliveryTask } from './tasks'

export type PlanningStatus = 'queued' | 'running' | 'succeeded' | 'failed'

export const routeStatuses = {
  assigned: { label: '已分配', color: 'primary' },
  delivering: { label: '配送中', color: 'info' },
  completed: { label: '已完成', color: 'success' },
} as const
export type RouteStatus = keyof typeof routeStatuses

export interface PlanningVehicleSelection {
  vehicleId: number
  driverId: number
  latestReturnAt: string
}

export interface PlanningSubmitRequest {
  requestKey: string
  taskIds: number[]
  plannedDepartureAt: string
  vehicles: PlanningVehicleSelection[]
}

interface PlanningSubmitResponse {
  jobId: number
  status: PlanningStatus
  createdAt: string
}

export interface PlanningJob extends PlanningSubmitResponse {
  warehouseId: number
  warehouseName: string | null
  businessDate: string
  requestedBy: number
  requestedByName: string | null
  taskCount: number
  plannedDepartureAt: string
  errorMessage: string | null
}

export interface PlanningStop {
  taskId: number
  taskDisplayCode?: string | null
  arrivalAt: string
  serviceStartAt: string
  departureAt: string
  sequenceNo?: number
  taskSnapshot?: DeliveryTask
}

export interface PlanningRoute {
  status?: RouteStatus
  vehicleId: number
  vehiclePlateNumber?: string | null
  driverId: number
  driverName?: string | null
  stops: PlanningStop[]
  returnAt: string
  distanceMeters: number
  totalWeightKg?: number
  totalVolumeM3?: number
}

export interface PlanningResult {
  adoptedBatchId?: number | null
  source?: string
  status?: 'failed'
  errorMessage?: string
  routes: PlanningRoute[]
  unassignedTaskIds: number[]
  unassignedTasks: DeliveryTask[]
  unassignedReasons?: Record<string, string>
}

export type MapCoordinate = [longitude: number, latitude: number]

export interface PlanningMapRoute {
  vehicleId: number
  stops: { taskId: number | null; longitude: number; latitude: number }[]
  segments: MapCoordinate[][]
}

export interface RouteMapData {
  source: string
  routes: PlanningMapRoute[]
}

export function submitPlanningJob(body: PlanningSubmitRequest, signal: AbortSignal) {
  return sessionRequest<PlanningSubmitResponse>('/planning-jobs', { method: 'POST', body, signal })
}

export function listPlanningJobs(page: number, signal: AbortSignal) {
  return sessionRequest<{ records: PlanningJob[]; total: number; totalPages: number }>(
    `/planning-jobs?page=${page}`,
    { signal },
  )
}

export function getPlanningJobResult(jobId: number, signal: AbortSignal) {
  return sessionRequest<PlanningResult>(`/planning-jobs/${jobId}/result`, { signal })
}

export function getPlanningJobMapData(jobId: number, signal: AbortSignal) {
  return sessionRequest<RouteMapData>(`/planning-jobs/${jobId}/map-data`, { signal })
}

export function adoptPlanningJob(jobId: number, signal: AbortSignal) {
  return sessionRequest<{
    batchId: number
    batchNo: string
    status: string
    adoptedAt: string
  }>(`/planning-jobs/${jobId}/adopt`, { method: 'POST', signal })
}

export function deletePlanningJob(jobId: number, signal: AbortSignal) {
  return sessionRequest<void>(`/planning-jobs/${jobId}`, { method: 'DELETE', signal })
}

export async function adoptAndRemovePlanningJob(jobId: number, signal: AbortSignal) {
  const adopted = await adoptPlanningJob(jobId, signal)
  signal.throwIfAborted()
  try {
    await deletePlanningJob(jobId, signal)
  } catch (error) {
    if (signal.aborted) throw error
    // Another request may already have removed the same source record.
    if (!(error instanceof ApiError && error.code === 'PLANNING_JOB_NOT_FOUND')) {
      return { ...adopted, removalError: error }
    }
  }
  return { ...adopted, removalError: null }
}
