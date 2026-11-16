<script lang="ts">
export interface OperationNoticeMessage {
  message: string
  variant: 'success' | 'destructive'
}
</script>

<script setup lang="ts">
import { watch } from 'vue'
import { Alert, AlertDescription } from '@/components/ui/alert'

const notice = defineModel<OperationNoticeMessage | null>({ required: true })

watch(notice, (message, _, onCleanup) => {
  if (!message) return
  const timer = setTimeout(() => {
    notice.value = null
  }, 3000)
  onCleanup(() => clearTimeout(timer))
})
</script>

<template>
  <Teleport to="body">
    <div
      aria-live="polite"
      aria-atomic="true"
      class="pointer-events-none fixed inset-x-4 top-4 z-[110] sm:inset-x-auto sm:end-6 sm:w-96"
    >
      <Alert
        v-if="notice"
        :variant="notice.variant"
        role="presentation"
        class="bg-white px-4 py-3 shadow-theme-lg dark:bg-gray-900"
      >
        <AlertDescription>{{ notice.message }}</AlertDescription>
      </Alert>
    </div>
  </Teleport>
</template>
