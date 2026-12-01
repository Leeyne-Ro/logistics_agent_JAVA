<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '@/api/client'
import { adoptPlanningJob, getPlanningJobResult, type PlanningResult } from '@/api/planningJobs'
import { currentUser } from '@/api/session'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import PlanningRoutes from '@/components/planning/PlanningRoutes.vue'
import TaskTable from '@/components/tasks/TaskTable.vue'
import FeedbackNotice from '@/components/common/FeedbackNotice.vue'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription,
  DialogFooter,
} from '@/components/ui/dialog'
import { locale, t } from '@/i18n'
import { ArrowLeftIcon } from '@/icons/layout'

const route = useRoute()
const router = useRouter()
const result = ref<PlanningResult | null>(null)
const loadError = ref('')
const loading = ref(false)
const refresh = ref(0)
const jobId = computed(() => Number(route.params.jobId))
const unassignedTasks = computed(() => result.value?.unassignedTasks ?? [])
const assignedCount = computed(
  () => result.value?.routes.reduce((count, route) => count + route.stops.length, 0) ?? 0,
)
const canAdopt = computed(
  () =>
    !loading.value &&
    !loadError.value &&
    result.value &&
    result.value.status !== 'failed' &&
    assignedCount.value > 0 &&
    !result.value.adoptedBatchId,
)
const confirmOpen = ref(false)
const adopting = ref(false)
const adoptError = ref('')
let adoptionRequest: AbortController | undefined
const dialogOpen = computed({
  get: () => confirmOpen.value,
  set: (open: boolean) => {
    if (!adopting.value) confirmOpen.value = open
  },
})

function openConfirmation() {
  adoptError.value = ''
  confirmOpen.value = true
}

async function adopt() {
  if (!canAdopt.value || adopting.value) return
  const id = jobId.value
  const controller = new AbortController()
  adoptionRequest = controller
  adopting.value = true
  adoptError.value = ''
  try {
    const adopted = await adoptPlanningJob(id, controller.signal)
    if (controller.signal.aborted || id !== jobId.value) return
    if (result.value) result.value.adoptedBatchId = adopted.batchId
    confirmOpen.value = false
    await router.push({ name: 'BatchDetail', params: { batchId: adopted.batchId } })
  } catch (error) {
    if (!controller.signal.aborted) {
      confirmOpen.value = false
      adoptError.value = errorMessage(error, t('采用失败，请重试。'))
    }
  } finally {
    if (adoptionRequest === controller) adopting.value = false
  }
}

watch(jobId, () => {
  adoptionRequest?.abort()
  adopting.value = false
  confirmOpen.value = false
  adoptError.value = ''
})
watch(
  [jobId, locale, refresh],
  async ([id], previous, onCleanup) => {
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    loading.value = true
    loadError.value = ''
    if (id !== previous?.[0]) result.value = null
    try {
      const loaded = await getPlanningJobResult(id, controller.signal)
      if (!controller.signal.aborted) result.value = loaded
    } catch (error) {
      if (!controller.signal.aborted) {
        result.value = null
        loadError.value = errorMessage(error, t('无法加载规划结果。'))
      }
    } finally {
      if (!controller.signal.aborted) loading.value = false
    }
  },
  { immediate: true },
)
onUnmounted(() => adoptionRequest?.abort())
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('规划结果')">
      <template #title-start>
        <Button as-child variant="ghost" size="icon-sm">
          <RouterLink
            :to="{ name: 'Batches', query: { records: '1' } }"
            :aria-label="t('返回规划记录')"
          >
            <ArrowLeftIcon aria-hidden="true" class="rtl:rotate-180" />
          </RouterLink>
        </Button>
      </template>
    </PageBreadcrumb>
    <div class="space-y-6">
      <FeedbackNotice
        v-if="loadError || adoptError"
        variant="destructive"
        :message="loadError || adoptError"
      />
      <p v-if="loading" role="status" class="text-sm text-gray-500 dark:text-gray-400">
        {{ t('正在加载…') }}
      </p>
      <FeedbackNotice
        v-if="result?.status === 'failed'"
        variant="destructive"
        :message="result.errorMessage || t('计算失败')"
      />
      <PlanningRoutes
        :job-id="jobId"
        :routes="result?.status === 'failed' ? [] : (result?.routes ?? [])"
        :show-routes="
          !!result &&
          result.status !== 'failed' &&
          result.source === 'amap_driving' &&
          result.routes.length > 0
        "
        :none-assigned="
          !!result &&
          result.status !== 'failed' &&
          !result.routes.length &&
          result.unassignedTaskIds.length > 0
        "
      >
        <template #header-actions>
          <div class="ms-auto flex flex-wrap items-center gap-3">
            <template v-if="result?.adoptedBatchId">
              <Badge color="success">{{ t('已采用') }}</Badge>
              <Button as-child variant="outline">
                <RouterLink
                  :to="{ name: 'BatchDetail', params: { batchId: result.adoptedBatchId } }"
                  >{{ t('查看配送批次') }}</RouterLink
                >
              </Button>
            </template>
            <Button v-else :disabled="!canAdopt || adopting" @click="openConfirmation">
              {{ adopting ? t('正在采用…') : t('确认采用') }}
            </Button>
          </div>
        </template>
      </PlanningRoutes>
      <ComponentCard
        v-if="result && (result.unassignedTaskIds.length > 0 || unassignedTasks.length > 0)"
        :title="t('未安排任务')"
      >
        <TaskTable
          :tasks="unassignedTasks"
          :show-warehouse="currentUser?.role === 'system_admin'"
        >
          <template #reason="{ task }">
            <span
              class="block min-w-48 max-w-sm truncate"
              :title="result.unassignedReasons?.[String(task.id)] || t('本次搜索未安排')"
              >{{ result.unassignedReasons?.[String(task.id)] || t('本次搜索未安排') }}</span
            >
          </template>
        </TaskTable>
        <FeedbackNotice
          v-if="
            unassignedTasks.length < result.unassignedTaskIds.length ||
            (result.status === 'failed' && !unassignedTasks.length)
          "
          :message="t('未能读取本次任务清单。')"
        />
      </ComponentCard>
    </div>
    <Dialog v-model:open="dialogOpen">
      <DialogContent
        :show-close-button="!adopting"
        @escape-key-down="adopting && $event.preventDefault()"
        @interact-outside="adopting && $event.preventDefault()"
      >
        <DialogHeader>
          <DialogTitle>{{ t('确认采用') }}</DialogTitle>
          <DialogDescription>{{ t('采用后生成配送批次。') }}</DialogDescription>
        </DialogHeader>
        <dl class="grid grid-cols-3 gap-3 text-center text-sm">
          <div
            v-for="entry in [
              [t('路线数'), result?.routes.length ?? 0],
              [t('已安排任务数'), assignedCount],
              [t('未安排任务数'), result?.unassignedTaskIds.length ?? 0],
            ]"
            :key="entry[0]"
            class="space-y-2"
          >
            <dt class="text-gray-500 dark:text-gray-400">{{ entry[0] }}</dt>
            <dd class="text-xl font-semibold tabular-nums text-gray-800 dark:text-white/90">
              {{ entry[1] }}
            </dd>
          </div>
        </dl>
        <DialogFooter>
          <Button variant="outline" :disabled="adopting" @click="confirmOpen = false">{{
            t('取消')
          }}</Button>
          <Button :disabled="adopting || !canAdopt" @click="adopt">{{
            adopting ? t('正在采用…') : t('确认采用')
          }}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  </AdminLayout>
</template>
