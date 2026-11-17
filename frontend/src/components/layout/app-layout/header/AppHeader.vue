<script setup lang="ts">
import { t } from '@/i18n'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { errorMessage } from '@/api/client'
import { currentUser, roleLabels, signOut } from '@/api/session'
import LanguageSwitcher from '@/components/common/LanguageSwitcher.vue'
import OperationNotice, {
  type OperationNoticeMessage,
} from '@/components/common/OperationNotice.vue'
import { Avatar, AvatarFallback } from '@/components/ui/avatar'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { useSidebar } from '@/components/ui/sidebar'
import {
  AspectFullscreenIcon,
  ChevronDownIcon,
  LockIcon,
  LogOutIcon,
  MenuTwoIcon,
  UserIcon,
  XIcon,
} from '@/icons/layout'
import { getInitials } from '@/utils'
import ThemeToggleButton from '../../header/theme-toggler/ThemeToggler.vue'

const { openMobile, toggleSidebar } = useSidebar()
const fullscreen = ref(false)
const fullscreenAvailable = ref(false)
const signingOut = ref(false)
const notice = ref<OperationNoticeMessage | null>(null)
const fullscreenLabel = computed(() => t(fullscreen.value ? '退出全屏' : '全屏'))

function syncFullscreen() {
  fullscreen.value = Boolean(document.fullscreenElement)
}

async function toggleFullscreen() {
  const exiting = Boolean(document.fullscreenElement)
  try {
    if (exiting) await document.exitFullscreen()
    else await document.documentElement.requestFullscreen()
  } catch {
    notice.value = {
      message: t(exiting ? '退出全屏失败。' : '进入全屏失败。'),
      variant: 'destructive',
    }
  }
}

async function logout() {
  if (signingOut.value) return
  signingOut.value = true
  try {
    await signOut()
  } catch (error) {
    notice.value = {
      message: errorMessage(error, t('退出登录失败，请稍后重试。')),
      variant: 'destructive',
    }
  } finally {
    signingOut.value = false
  }
}

onMounted(() => {
  fullscreenAvailable.value = document.fullscreenEnabled
  syncFullscreen()
  document.addEventListener('fullscreenchange', syncFullscreen)
})
onUnmounted(() => document.removeEventListener('fullscreenchange', syncFullscreen))
</script>

<template>
  <header
    class="sticky top-0 z-50 flex w-full shrink-0 items-center gap-3 border-b border-gray-200 bg-white px-3 py-3 sm:px-6 dark:border-gray-800 dark:bg-gray-900"
  >
    <Button
      variant="outline"
      size="icon"
      class="text-gray-500 dark:text-gray-400"
      :aria-label="t('切换侧栏')"
      @click="toggleSidebar"
    >
      <XIcon v-if="openMobile" class="size-6" />
      <MenuTwoIcon v-else class="size-auto! rtl:-scale-x-100" />
    </Button>

    <RouterLink
      to="/"
      class="min-w-0 truncate text-sm font-semibold text-gray-800 dark:text-white/90"
    >
      {{ t('Delivery Routes') }}
    </RouterLink>

    <div class="ms-auto flex shrink-0 items-center gap-1.5 sm:gap-2">
      <Button
        v-if="fullscreenAvailable"
        variant="outline"
        size="icon"
        :aria-label="fullscreenLabel"
        :title="fullscreenLabel"
        :aria-pressed="fullscreen"
        @click="toggleFullscreen"
      >
        <AspectFullscreenIcon class="size-5" />
      </Button>
      <LanguageSwitcher />
      <ThemeToggleButton />
      <DropdownMenu v-if="currentUser">
        <DropdownMenuTrigger as-child>
          <Button
            variant="ghost"
            :disabled="signingOut"
            :aria-label="t('用户菜单') + ' · ' + currentUser.name"
            :title="currentUser.name + ' · ' + currentUser.username"
            class="h-auto gap-2 p-1 text-gray-800 dark:text-gray-100"
          >
            <Avatar size="sm" aria-hidden="true">
              <AvatarFallback>{{
                getInitials(currentUser.name || currentUser.username)
              }}</AvatarFallback>
            </Avatar>
            <span class="hidden max-w-32 text-start sm:block">
              <span class="block truncate text-sm font-medium">{{ currentUser.name }}</span>
              <span class="block truncate text-xs text-gray-500 dark:text-gray-400">
                {{ t(roleLabels[currentUser.role]) }}
              </span>
            </span>
            <ChevronDownIcon class="hidden size-4 sm:block" aria-hidden="true" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end" class="min-w-44">
          <DropdownMenuItem to="/profile">
            <UserIcon aria-hidden="true" />
            {{ t('个人信息') }}
          </DropdownMenuItem>
          <DropdownMenuItem to="/profile/password">
            <LockIcon aria-hidden="true" />
            {{ t('修改密码') }}
          </DropdownMenuItem>
          <DropdownMenuSeparator />
          <DropdownMenuItem variant="destructive" :disabled="signingOut" @select="logout">
            <LogOutIcon aria-hidden="true" />
            {{ t('退出登录') }}
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
    </div>
    <OperationNotice v-model="notice" />
  </header>
</template>
