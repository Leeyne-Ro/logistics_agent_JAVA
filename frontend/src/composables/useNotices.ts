import { readonly, shallowRef } from 'vue'
import type { AlertVariant } from '@/components/ui/alert/variants'

export interface NoticeMessage {
  message: string
  variant: AlertVariant
}

const activeNotices = shallowRef<(NoticeMessage & { id: number })[]>([])
let nextId = 0
export const notices = readonly(activeNotices)

export function addNotice(message: NoticeMessage) {
  const id = ++nextId
  activeNotices.value = [...activeNotices.value, { ...message, id }]
  return id
}

export function removeNotice(id: number) {
  activeNotices.value = activeNotices.value.filter((notice) => notice.id !== id)
}

// 通知由全局容器承载，跳转页面后仍显示到超时结束。
export function showNotice(message: NoticeMessage) {
  const id = addNotice(message)
  setTimeout(() => removeNotice(id), 3000)
}
