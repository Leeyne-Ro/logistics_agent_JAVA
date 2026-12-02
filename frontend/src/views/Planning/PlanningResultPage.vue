<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '@/api/client'
import {
  adoptAndRemovePlanningJob,
  deletePlanningJob,
  getPlanningJobResult,
  type PlanningResult,
} from '@/api/planningJobs'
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
import { batchListQuery } from '@/utils/batchNavigation'
import { showNotice } from '@/composables/useNotices'

const route = useRoute()
const router = useRouter()
const planningResult = ref<PlanningResult | null>(null)
const loadError = ref('')
const loading = ref(false)
const deleting = ref(false)
const reloadKey = ref(0)
const jobId = computed(() => Number(route.params.jobId))
const unassignedTasks = computed(() => planningResult.value?.unassignedTasks ?? [])
const assignedTaskCount = computed(
  () => planningResult.value?.routes.reduce((count, route) => count + route.stops.length, 0) ?? 0,
)
const canAdopt = computed(
  () =>
    !loading.value &&
    !deleting.value &&
    !loadError.value &&
    planningResult.value &&
    planningResult.value.status !== 'failed' &&
    assignedTaskCount.value > 0 &&
    !planningResult.value.adoptedBatchId,
)
const adoptConfirmOpen = ref(false)
const adopting = ref(false)
const actionError = ref('')
let adoptionRequest: AbortController | undefined
let deletionRequest: AbortController | undefined
const deleteConfirmOpen = ref(false)
const canDelete = computed(
  () => !!planningResult.value && !loading.value && !adopting.value && !deleting.value,
)
const deleteDialogOpen = computed({
  get: () => deleteConfirmOpen.value,
  set: (open: boolean) => {
    if (!deleting.value) deleteConfirmOpen.value = open
  },
})

function openDeleteConfirmation() {
  if (!canDelete.value) return
  actionError.value = ''
  deleteConfirmOpen.value = true
}

async function removePlanning() {
  if (!canDelete.value) return
  const id = jobId.value
  const controller = new AbortController()
  deletionRequest = controller
  deleting.value = true
  actionError.value = ''
  try {
    await deletePlanningJob(id, controller.signal)
    if (controller.signal.aborted || id !== jobId.value) return
    deleteConfirmOpen.value = false
    await router.replace({
      name: 'Batches',
      query: { ...batchListQuery(route.query), records: '1' },
    })
    showNotice({ message: t('规划已删除。'), variant: 'success' })
  } catch (error) {
    if (!controller.signal.aborted) {
      deleteConfirmOpen.value = false
      actionError.value = errorMessage(error, t('删除规划失败，请重试。'))
    }
  } finally {
    if (deletionRequest === controller) deleting.value = false
  }
}
const adoptDialogOpen = computed({
  get: () => adoptConfirmOpen.value,
  set: (open: boolean) => {
    if (!adopting.value) adoptConfirmOpen.value = open
  },
})

function openAdoptConfirmation() {
  actionError.value = ''
  adoptConfirmOpen.value = true
}

async function adopt() {
  if (!canAdopt.value || adopting.value) return
  const id = jobId.value
  const controller = new AbortController()
  adoptionRequest = controller
  adopting.value = true
  actionError.value = ''
  let adoptionSucceeded = false
  try {
    const adopted = await adoptAndRemovePlanningJob(id, controller.signal)
    if (controller.signal.aborted || id !== jobId.value) return
    adoptionSucceeded = true
    if (planningResult.value) planningResult.value.adoptedBatchId = adopted.batchId
    adoptConfirmOpen.value = false
    await router.replace({
      name: 'BatchDetail',
      params: { batchId: adopted.batchId },
      query: batchListQuery(route.query),
    })
    if (adopted.removalError !== null) {
      showNotice({
        message: t`采用成功，但规划记录未移除：${errorMessage(adopted.removalError, t('删除规划失败，请重试。'))}`,
        variant: 'warning',
      })
    }
  } catch (error) {
    if (!controller.signal.aborted) {
      adoptConfirmOpen.value = false
      actionError.value = adoptionSucceeded
        ? t('采用成功，但无法打开配送批次详情。')
        : errorMessage(error, t('采用失败，请重试。'))
    }
  } finally {
    if (adoptionRequest === controller) adopting.value = false
  }
}

watch(jobId, () => {
  adoptionRequest?.abort()
  deletionRequest?.abort()
  deleting.value = false
  deleteConfirmOpen.value = false
  adopting.value = false
  adoptConfirmOpen.value = false
  actionError.value = ''
})
watch(
  [jobId, locale, reloadKey],
  async ([id], previous, onCleanup) => {
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    loading.value = true
    loadError.value = ''
    if (id !== previous?.[0]) planningResult.value = null
    try {
      const loaded = await getPlanningJobResult(id, controller.signal)
      if (!controller.signal.aborted) planningResult.value = loaded
    } catch (error) {
      if (!controller.signal.aborted) {
        planningResult.value = null
        loadError.value = errorMessage(error, t('无法加载规划结果。'))
      }
    } finally {
      if (!controller.signal.aborted) loading.value = false
    }
  },
  { immediate: true },
)
onUnmounted(() => {
  adoptionRequest?.abort()
  deletionRequest?.abort()
})
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('规划结果')">
      <template #title-start>
        <Button as-child variant="ghost" size="icon-sm">
          <RouterLink
            :to="{ name: 'Batches', query: { ...batchListQuery(route.query), records: '1' } }"
            :aria-label="t('返回规划记录')"
          >
            <ArrowLeftIcon aria-hidden="true" class="rtl:rotate-180" />
          </RouterLink>
        </Button>
      </template>
    </PageBreadcrumb>
    <div class="space-y-6">
      <FeedbackNotice
        v-if="loadError || actionError"
        variant="destructive"
        :message="loadError || actionError"
      />
      <p v-if="loading" role="status" class="text-sm text-gray-500 dark:text-gray-400">
        {{ t('正在加载…') }}
      </p>
      <FeedbackNotice
        v-if="planningResult?.status === 'failed'"
        variant="destructive"
        :message="planningResult.errorMessage || t('计算失败')"
      />
      <PlanningRoutes
        :job-id="jobId"
        :routes="planningResult?.status === 'failed' ? [] : (planningResult?.routes ?? [])"
        :show-routes="
          !!planningResult &&
          planningResult.status !== 'failed' &&
          planningResult.source === 'amap_driving' &&
          planningResult.routes.length > 0
        "
        :none-assigned="
          !!planningResult &&
          planningResult.status !== 'failed' &&
          !planningResult.routes.length &&
          planningResult.unassignedTaskIds.length > 0
        "
      >
        <template #header-actions>
          <div class="ms-auto flex flex-wrap items-center gap-3">
            <template v-if="planningResult?.adoptedBatchId">
              <Badge color="success">{{ t('已采用') }}</Badge>
              <Button as-child variant="outline">
                <RouterLink
                  :to="{
                    name: 'BatchDetail',
                    params: { batchId: planningResult.adoptedBatchId },
                    query: batchListQuery(route.query),
                  }"
                  >{{ t('查看配送批次') }}</RouterLink
                >
              </Button>
            </template>
            <Button v-else :disabled="!canAdopt || adopting" @click="openAdoptConfirmation">
              {{ adopting ? t('正在采用…') : t('确认采用') }}
            </Button>
            <Button variant="destructive" :disabled="!canDelete" @click="openDeleteConfirmation">
              {{ deleting ? t('正在删除…') : t('删除规划') }}
            </Button>
          </div>
        </template>
      </PlanningRoutes>
      <ComponentCard
        v-if="
          planningResult &&
          (planningResult.unassignedTaskIds.length > 0 || unassignedTasks.length > 0)
        "
        :title="t('未安排任务')"
      >
        <TaskTable
          :tasks="unassignedTasks"
          :show-warehouse="currentUser?.role === 'system_admin'"
          truncate-content
        >
          <template #reason="{ task }">
            <span
              class="block max-w-full truncate"
              :title="planningResult.unassignedReasons?.[String(task.id)] || t('本次搜索未安排')"
              >{{
                planningResult.unassignedReasons?.[String(task.id)] || t('本次搜索未安排')
              }}</span
            >
          </template>
        </TaskTable>
        <FeedbackNotice
          v-if="
            unassignedTasks.length < planningResult.unassignedTaskIds.length ||
            (planningResult.status === 'failed' && !unassignedTasks.length)
          "
          :message="t('未能读取本次任务清单。')"
        />
      </ComponentCard>
    </div>
    <Dialog v-model:open="adoptDialogOpen">
      <DialogContent
        :show-close-button="!adopting"
        @escape-key-down="adopting && $event.preventDefault()"
        @interact-outside="adopting && $event.preventDefault()"
      >
        <DialogHeader>
          <DialogTitle>{{ t('确认采用') }}</DialogTitle>
          <DialogDescription class="sr-only">{{ t('规划结果') }}</DialogDescription>
        </DialogHeader>
        <dl class="grid grid-cols-3 gap-3 text-center text-sm">
          <div
            v-for="entry in [
              [t('路线数'), planningResult?.routes.length ?? 0],
              [t('已安排任务数'), assignedTaskCount],
              [t('未安排任务数'), planningResult?.unassignedTaskIds.length ?? 0],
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
          <Button variant="outline" :disabled="adopting" @click="adoptConfirmOpen = false">{{
            t('取消')
          }}</Button>
          <Button :disabled="adopting || !canAdopt" @click="adopt">{{
            adopting ? t('正在采用…') : t('确认采用')
          }}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
    <Dialog v-model:open="deleteDialogOpen">
      <DialogContent
        :show-close-button="!deleting"
        @escape-key-down="deleting && $event.preventDefault()"
        @interact-outside="deleting && $event.preventDefault()"
      >
        <DialogHeader>
          <DialogTitle>{{ t('删除规划') }}</DialogTitle>
          <DialogDescription>{{ t`确认永久删除规划记录 #${jobId}？` }}</DialogDescription>
        </DialogHeader>
        <DialogFooter>
          <Button variant="outline" :disabled="deleting" @click="deleteConfirmOpen = false">{{
            t('取消')
          }}</Button>
          <Button variant="destructive" :disabled="!canDelete" @click="removePlanning">{{
            deleting ? t('正在删除…') : t('确认删除')
          }}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  </AdminLayout>
</template>
