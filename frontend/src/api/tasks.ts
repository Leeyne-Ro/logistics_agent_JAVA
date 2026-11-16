import { sessionRequest } from './session'
import type { Warehouse } from './warehouses'

export { listAllWarehouses as listTaskWarehouses } from './warehouses'

export const taskStatuses = {
  pending_ready: { label: '待备齐', color: 'warning' },
  ready: { label: '已备齐', color: 'success' },
  assigned: { label: '已分配', color: 'primary' },
  delivering: { label: '配送中', color: 'info' },
  completed: { label: '已完成', color: 'success' },
  cancelled: { label: '已取消', color: 'gray' },
} as const

export type TaskStatus = keyof typeof taskStatuses

export interface DeliveryTask {
  id: number
  displayCode: string
  warehouseId: number
  warehouseName: string | null
  storeId: number
  externalTaskNo: string | null
  sourceType: 'manual' | 'csv'
  storeNameSnapshot: string
  deliveryAddress: string
  businessDate: string
  weightKg: number
  volumeM3: number
  receiveWindowStart: string
  receiveWindowEnd: string
  serviceDurationSeconds: number
  status: TaskStatus
  remark: string | null
  deletable: boolean
  cancelReason: string | null
  cancelledBy: number | null
  cancelledByUsername: string | null
  cancelledByName: string | null
  cancelledAt: string | null
  version: number
}

interface Page<T> {
  records: T[]
  total: number
  page: number
  totalPages: number
}

export type WarehouseOption = Pick<Warehouse, 'id' | 'displayCode' | 'name' | 'enabled'>

export interface StoreOption {
  id: number
  displayCode: string
  name: string
  defaultReceiveStart: string | null
  defaultReceiveEnd: string | null
  defaultServiceDurationSeconds: number | null
}

export interface TaskFormValues {
  storeId: number
  businessDate: string
  weightKg: number
  volumeM3: number
  receiveWindowStart: string
  receiveWindowEnd: string
  serviceDurationSeconds: number
  remark: string | null
}

export interface TaskCreateValues extends TaskFormValues {
  warehouseId?: number
  externalTaskNo?: string
}

interface TaskQuery {
  page: number
  businessDate: string
  status: TaskStatus | ''
  warehouseId?: number
}

export function listTasks(
  { page, businessDate, status, warehouseId }: TaskQuery,
  signal: AbortSignal,
) {
  const params = new URLSearchParams({ page: String(page), size: '15' })
  if (businessDate) params.set('businessDate', businessDate)
  if (status) params.set('status', status)
  if (warehouseId !== undefined) params.set('warehouseId', String(warehouseId))
  return sessionRequest<Page<DeliveryTask>>(`/tasks?${params}`, { signal })
}

export async function listTaskStores(signal: AbortSignal) {
  const options: StoreOption[] = []
  for (let page = 1; ; page++) {
    const result = await sessionRequest<Page<StoreOption>>(
      `/tasks/store-options?page=${page}&size=100`,
      { signal },
    )
    options.push(...result.records)
    if (page >= result.totalPages || result.records.length === 0) return options
  }
}

export function createTask(body: TaskCreateValues) {
  return sessionRequest<DeliveryTask>('/tasks', { method: 'POST', body })
}

export function updateTask(id: number, version: number, values: TaskFormValues) {
  return sessionRequest<DeliveryTask>(`/tasks/${id}`, {
    method: 'PUT',
    body: { ...values, version },
  })
}

export function markTaskReady(id: number, version: number) {
  return sessionRequest<DeliveryTask>(`/tasks/${id}/ready`, {
    method: 'PATCH',
    body: { version },
  })
}

export function cancelTask(id: number, version: number, reason: string) {
  return sessionRequest<DeliveryTask>(`/tasks/${id}/cancel`, {
    method: 'PATCH',
    body: { version, reason },
  })
}

export function deleteTask(id: number, version: number) {
  return sessionRequest<void>(`/tasks/${id}?version=${version}`, { method: 'DELETE' })
}
