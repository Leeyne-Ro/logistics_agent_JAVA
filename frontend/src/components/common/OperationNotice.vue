<script lang="ts">
import type { NoticeMessage } from '@/composables/useNotices'
export type OperationNoticeMessage = NoticeMessage
</script>

<script setup lang="ts">
import { watch } from 'vue'
import { addNotice, removeNotice } from '@/composables/useNotices'

const notice = defineModel<OperationNoticeMessage | null>({ required: true })

watch(
  notice,
  (message, _, onCleanup) => {
    if (!message) return
    const id = addNotice(message)
    const timer = setTimeout(() => {
      notice.value = null
    }, 3000)
    onCleanup(() => {
      clearTimeout(timer)
      removeNotice(id)
    })
  },
  { immediate: true },
)
</script>

<template><slot /></template>
