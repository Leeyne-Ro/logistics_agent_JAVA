import { sessionRequest, type Role, type User } from './session'
import type { PageResponse } from './pagination'

interface UserQuery {
  page: number
  keyword: string
  role?: Role
  enabled?: boolean
  warehouseId?: number
}

export interface UserValues {
  username: string
  name: string
  phone: string
}

export type ManagedUser = User

export function listUsers(
  { page, keyword, role, enabled, warehouseId }: UserQuery,
  signal: AbortSignal,
) {
  const params = new URLSearchParams({ page: String(page), size: '15' })
  if (keyword) params.set('keyword', keyword)
  if (role) params.set('role', role)
  if (enabled !== undefined) params.set('enabled', String(enabled))
  if (warehouseId !== undefined) params.set('warehouseId', String(warehouseId))
  return sessionRequest<PageResponse<ManagedUser>>(`/users?${params}`, { signal })
}

export function createUser(body: UserValues & { role: Role; warehouseId?: number }) {
  return sessionRequest<ManagedUser>('/users', { method: 'POST', body })
}

export function updateUser(user: ManagedUser, values: UserValues) {
  return sessionRequest<ManagedUser>(`/users/${user.id}`, {
    method: 'PUT',
    body: { ...values, version: user.version },
  })
}

export function setUserEnabled(user: ManagedUser, enabled: boolean) {
  return sessionRequest<ManagedUser>(`/users/${user.id}/status`, {
    method: 'PATCH',
    body: { enabled, version: user.version },
  })
}

export function resetUserPassword(user: ManagedUser) {
  return sessionRequest<void>(`/users/${user.id}/password/reset`, {
    method: 'POST',
    body: { version: user.version },
  })
}
