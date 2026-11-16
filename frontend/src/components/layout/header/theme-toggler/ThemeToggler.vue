<script setup lang="ts">
import { t } from '@/i18n'
import { Button } from '@/components/ui/button'
import { useTheme } from '@/composables/useTheme'
import { MoonIcon, SunIcon } from '@/icons/layout'

const { toggleTheme, isDarkMode } = useTheme()
</script>

<template>
  <Button
    variant="outline"
    size="icon-lg"
    class="relative"
    :aria-label="t('切换主题')"
    @click="toggleTheme"
  >
    <SunIcon v-if="isDarkMode" />
    <MoonIcon v-else />
  </Button>
</template>
