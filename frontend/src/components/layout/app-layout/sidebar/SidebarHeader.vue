<script setup lang="ts">
import { RouterLink } from 'vue-router'
import { SidebarHeader } from '@/components/ui/sidebar'

interface AppSidebarHeaderProps {
  showContent: boolean
}

defineProps<AppSidebarHeaderProps>()
</script>

<template>
  <SidebarHeader class="px-5 py-8">
    <RouterLink to="/" class="flex items-center gap-3" aria-label="Delivery Routes">
      <img src="/images/logo/logo-icon.svg" alt="" width="32" height="32" class="size-8 shrink-0" />
      <span
        v-if="showContent"
        class="whitespace-nowrap text-xl font-semibold text-gray-900 dark:text-white"
      >
        Delivery Routes
      </span>
    </RouterLink>
  </SidebarHeader>
</template>
