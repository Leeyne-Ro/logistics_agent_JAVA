import { t } from '@/i18n'
import { readonly, shallowRef } from 'vue'
import { ApiError, apiRequest, errorMessage } from './client'

export const roleLabels = {
  system_admin: '系统管理员',
  warehouse_admin: '仓库管理员',
  dispatcher: '调度员',
  driver: '司机',
}

export type Role = keyof typeof roleLabels

export interface User {
  id: number
  username: string
  name: string
  phone: string
  displayCode: string
  enabled: boolean
  version: number
  role: Role
  warehouseId: number | null
  warehouseName: string | null
}

const user = shallowRef<User | null>(null)
const restoreError = shallowRef('')
const reauthNotice = shallowRef('')
let pendingRestore: Promise<User | null> | undefined

export const currentUser = readonly(user)
export const sessionRestoreError = readonly(restoreError)
export const sessionReauthNotice = readonly(reauthNotice)

function requireSignIn(message: string) {
  reauthNotice.value = message
  user.value = null
}

export function syncCurrentUser(account: User) {
  if (account.id !== user.value?.id) return
  // The backend invalidates the existing session when the login name changes.
  if (account.username === user.value.username) user.value = account
  else requireSignIn('用户名已更新，请使用新用户名重新登录。')
}

export function restoreSession() {
  if (user.value) return Promise.resolve(user.value)

  pendingRestore ??= apiRequest<User>('/auth/me')
    .then((account) => {
      user.value = account
      restoreError.value = ''
      return account
    })
    .catch((error: unknown) => {
      restoreError.value =
        error instanceof ApiError && error.status === 401
          ? ''
          : errorMessage(error, t('暂时无法连接服务器，请稍后重试。'))
      return null
    })
    .finally(() => {
      pendingRestore = undefined
    })

  return pendingRestore
}

export async function signIn(credentials: { username: string; password: string }) {
  restoreError.value = ''
  user.value = await apiRequest<User>('/auth/login', { method: 'POST', body: credentials })
  reauthNotice.value = ''
}

export async function refreshCurrentUser(signal?: AbortSignal) {
  const account = await sessionRequest<User>('/auth/me', { signal })
  if (!signal?.aborted) syncCurrentUser(account)
  return account
}

export async function updateOwnProfile(
  body: Pick<User, 'username' | 'name' | 'phone' | 'version'>,
) {
  const account = await sessionRequest<User>('/auth/me', { method: 'PUT', body })
  syncCurrentUser(account)
  return account
}

export async function changeOwnPassword(body: {
  oldPassword: string
  newPassword: string
  confirmPassword: string
}) {
  const accountId = user.value?.id
  await sessionRequest<void>('/auth/password', { method: 'PUT', body })
  if (accountId !== undefined && accountId === user.value?.id) {
    requireSignIn('密码已修改，请使用新密码重新登录。')
  }
}

export async function signOut() {
  await apiRequest<void>('/auth/logout', { method: 'POST' })
  user.value = null
}

export async function sessionRequest<T>(
  path: string,
  options?: Parameters<typeof apiRequest>[1],
): Promise<T> {
  const account = user.value
  try {
    return await apiRequest<T>(path, options)
  } catch (error) {
    if (error instanceof ApiError && error.status === 401 && user.value === account) {
      user.value = null
    }
    throw error
  }
}
