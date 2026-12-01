<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { t } from '@/i18n'
import { canOpen } from '@/router'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import { navItems } from '@/components/layout/app-layout/sidebar/data'
import { Button } from '@/components/ui/button'
import { ChevronRightIcon, ClockIcon, KeyIcon, UserCircleIcon } from '@/icons/layout'

const router = useRouter()
const pages = [
  ...navItems.flatMap(({ path, name, icon }) =>
    path && path !== '/' ? [{ path, name, icon }] : [],
  ),
  { path: '/batches?records=1', name: '规划记录', icon: ClockIcon },
  { path: '/profile', name: '个人信息', icon: UserCircleIcon },
  { path: '/profile/password', name: '修改密码', icon: KeyIcon },
]
const entries = computed(() =>
  pages.filter((page) => canOpen(router.resolve(page.path).meta.roles)),
)
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('工作台')" />
    <ComponentCard :title="t('快捷入口')">
      <div class="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
        <Button
          v-for="entry in entries"
          :key="entry.path"
          as-child
          variant="outline"
          class="h-auto min-w-0 justify-start gap-3 p-4 text-start"
        >
          <RouterLink :to="entry.path">
            <span
              class="flex size-10 shrink-0 items-center justify-center rounded-xl bg-gray-100 text-brand-500 dark:bg-gray-800 dark:text-brand-400"
            >
              <component :is="entry.icon" class="size-5" aria-hidden="true" />
            </span>
            <span class="min-w-0 flex-1 truncate">{{ t(entry.name) }}</span>
            <ChevronRightIcon
              class="size-4 shrink-0 text-gray-400 rtl:rotate-180"
              aria-hidden="true"
            />
          </RouterLink>
        </Button>
      </div>
    </ComponentCard>
  </AdminLayout>
</template>
