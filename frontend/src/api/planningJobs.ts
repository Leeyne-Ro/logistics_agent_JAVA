import { sessionRequest } from './session'
import type { DeliveryTask } from './tasks'

export type PlanningStatus = 'queued' | 'running' | 'succeeded' | 'failed'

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

interface PlanningStop {
  taskId: number
  taskDisplayCode?: string | null
  arrivalAt: string
  serviceStartAt: string
  departureAt: string
}

export interface PlanningResult {
  source?: string
  status?: 'failed'
  errorMessage?: string
  routes: {
    vehicleId: number
    vehiclePlateNumber?: string | null
    driverId: number
    driverName?: string | null
    stops: PlanningStop[]
    returnAt: string
    distanceMeters: number
  }[]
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

interface PlanningJobMapData {
  jobId: number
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
  return sessionRequest<PlanningJobMapData>(`/planning-jobs/${jobId}/map-data`, { signal })
}
