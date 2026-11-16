<script setup lang="ts">
import { t } from '@/i18n'
import { Button } from '@/components/ui/button'
import { useTheme } from '@/composables/useTheme'
import { MoonIcon, SunIcon } from '@/icons/layout'

const { toggleTheme } = useTheme()
</script>

<template>
  <Button class="size-14 rounded-full" :aria-label="t('切换主题')" @click="toggleTheme">
    <MoonIcon class="block dark:hidden" />
    <SunIcon class="hidden dark:block" />
  </Button>
</template>
