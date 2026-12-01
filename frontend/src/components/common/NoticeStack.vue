<script setup lang="ts">
import { notices } from '@/composables/useNotices'
import { Alert, AlertDescription } from '@/components/ui/alert'
</script>

<template>
  <Teleport to="body">
    <div
      aria-live="polite"
      aria-atomic="false"
      class="pointer-events-none fixed inset-x-4 top-4 z-[110] flex flex-col gap-3 sm:inset-x-auto sm:end-6 sm:w-96"
    >
      <Alert
        v-for="notice in notices"
        :key="notice.id"
        :variant="notice.variant"
        role="status"
        class="bg-white px-4 py-3 shadow-theme-lg dark:bg-gray-900"
      >
        <AlertDescription>{{ notice.message }}</AlertDescription>
      </Alert>
    </div>
  </Teleport>
</template>
