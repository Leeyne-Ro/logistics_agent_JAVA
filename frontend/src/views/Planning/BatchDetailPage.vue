<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { errorMessage } from '@/api/client'
import {
  getDispatchBatch,
  batchRouteForDisplay,
  batchStatuses,
  type BatchDetail,
} from '@/api/dispatchBatches'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import PlanningRoutes from '@/components/planning/PlanningRoutes.vue'
import FeedbackNotice from '@/components/common/FeedbackNotice.vue'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { locale, t } from '@/i18n'
import { ArrowLeftIcon } from '@/icons/layout'
import { formatTaskDateTime } from '@/utils/taskTime'
import { batchListQuery } from '@/utils/batchNavigation'

const route = useRoute()
const batchId = computed(() => Number(route.params.batchId))
const batch = ref<BatchDetail | null>(null)
const batchRoutes = computed(() => batch.value?.routes.map(batchRouteForDisplay) ?? [])
const loading = ref(false)
const loadError = ref('')
const reloadKey = ref(0)
watch(
  [batchId, locale, reloadKey],
  async ([id], previous, onCleanup) => {
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    if (id !== previous?.[0]) batch.value = null
    loading.value = true
    loadError.value = ''
    try {
      const loaded = await getDispatchBatch(id, controller.signal)
      if (!controller.signal.aborted) batch.value = loaded
    } catch (error) {
      if (!controller.signal.aborted) {
        batch.value = null
        loadError.value = errorMessage(error, t('无法加载配送批次详情。'))
      }
    } finally {
      if (!controller.signal.aborted) loading.value = false
    }
  },
  { immediate: true },
)
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="batch?.batchNo || t('配送批次详情')">
      <template #title-start>
        <Button as-child variant="ghost" size="icon-sm">
          <RouterLink
            :to="{ name: 'Batches', query: batchListQuery(route.query) }"
            :aria-label="t('返回配送批次')"
            ><ArrowLeftIcon aria-hidden="true" class="rtl:rotate-180"
          /></RouterLink>
        </Button>
      </template>
    </PageBreadcrumb>
    <div class="space-y-6">
      <p v-if="loading" role="status" class="text-sm text-gray-500 dark:text-gray-400">
        {{ t('正在加载…') }}
      </p>
      <FeedbackNotice v-if="loadError" variant="destructive" :message="loadError" />
      <ComponentCard v-if="batch" :title="t('批次资料')">
        <dl class="grid gap-5 text-sm sm:grid-cols-2 md:grid-cols-3 xl:grid-cols-6">
          <div
            v-for="entry in [
              [t('发出仓库'), batch.warehouseSnapshot.name],
              [t('配送日期'), batch.businessDate],
              [t('计划出发时间'), formatTaskDateTime(batch.plannedDepartureAt)],
              [t('采用人'), batch.adoptedByName || '—'],
              [t('采用时间'), formatTaskDateTime(batch.adoptedAt)],
            ]"
            :key="entry[0]"
            class="space-y-1"
          >
            <dt class="text-gray-500 dark:text-gray-400">{{ entry[0] }}</dt>
            <dd class="break-words font-medium text-gray-800 dark:text-white/90">{{ entry[1] }}</dd>
          </div>
          <div class="space-y-1">
            <dt class="text-gray-500 dark:text-gray-400">{{ t('批次状态') }}</dt>
            <dd>
              <Badge :color="batchStatuses[batch.status].color">{{
                t(batchStatuses[batch.status].label)
              }}</Badge>
            </dd>
          </div>
        </dl>
      </ComponentCard>
      <PlanningRoutes
        :batch-id="batchId"
        :routes="batchRoutes"
        :show-routes="!!batch && batchRoutes.length > 0"
      />
    </div>
  </AdminLayout>
</template>
