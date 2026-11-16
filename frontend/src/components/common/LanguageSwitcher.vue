<script setup lang="ts">
import { locale, setLocale, t } from '@/i18n'
import { GlobeIcon } from '@/icons/layout'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
</script>

<template>
  <DropdownMenu>
    <DropdownMenuTrigger as-child>
      <Button variant="outline" size="icon" :aria-label="t('语言')" :title="t('语言')">
        <GlobeIcon class="size-5" />
      </Button>
    </DropdownMenuTrigger>
    <DropdownMenuContent align="end">
      <DropdownMenuItem lang="zh-CN" @select="setLocale('zh-CN')">
        简体中文 <span v-if="locale === 'zh-CN'" aria-hidden="true" class="ms-auto">✓</span>
      </DropdownMenuItem>
      <DropdownMenuItem lang="en" @select="setLocale('en')">
        English <span v-if="locale === 'en'" aria-hidden="true" class="ms-auto">✓</span>
      </DropdownMenuItem>
    </DropdownMenuContent>
  </DropdownMenu>
</template>
