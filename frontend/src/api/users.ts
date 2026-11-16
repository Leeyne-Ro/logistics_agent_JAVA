import { sessionRequest, type Role, type User } from './session'

export interface UserValues {
  username: string
  name: string
  phone: string
}

export interface ManagedUser extends User, UserValues {
  displayCode: string
  enabled: boolean
  version: number
}

export function listUsers(
  {
    page,
    keyword,
    role,
    enabled,
    warehouseId,
  }: {
    page: number
    keyword: string
    role?: Role
    enabled?: boolean
    warehouseId?: number
  },
  signal: AbortSignal,
) {
  const params = new URLSearchParams({ page: String(page), size: '15' })
  if (keyword) params.set('keyword', keyword)
  if (role) params.set('role', role)
  if (enabled !== undefined) params.set('enabled', String(enabled))
  if (warehouseId !== undefined) params.set('warehouseId', String(warehouseId))
  return sessionRequest<{
    records: ManagedUser[]
    total: number
    page: number
    totalPages: number
  }>(`/users?${params}`, { signal })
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
