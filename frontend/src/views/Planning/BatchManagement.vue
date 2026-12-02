<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { errorMessage } from '@/api/client'
import { listPlanningJobs, type PlanningJob, type PlanningStatus } from '@/api/planningJobs'
import {
  listDispatchBatches,
  batchStatuses,
  type BatchStatus,
  type DispatchBatch,
} from '@/api/dispatchBatches'
import { currentUser } from '@/api/session'
import { listAllWarehouses, type Warehouse } from '@/api/warehouses'
import { Field, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import EmptyTableRow from '@/components/common/EmptyTableRow.vue'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import FeedbackNotice from '@/components/common/FeedbackNotice.vue'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import { Pagination, PaginationContent, PaginationItem } from '@/components/ui/pagination'
import {
  listTableClasses,
  Table,
  TableBody,
  TableCell,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import { locale, t } from '@/i18n'
import { XIcon } from '@/icons/layout'
import { formatTaskDateTime } from '@/utils/taskTime'
import { batchListQuery } from '@/utils/batchNavigation'

const planningStatusLabels = {
  queued: { label: '排队中', color: 'gray' },
  running: { label: '规划中', color: 'info' },
  succeeded: { label: '计算成功', color: 'success' },
  failed: { label: '计算失败', color: 'error' },
} as const satisfies Record<PlanningStatus, unknown>

const route = useRoute()
const router = useRouter()

const batchColumns = ['批次编号', '发出仓库', '配送日期', '路线数', '任务数', '状态', '操作']
const batches = ref<DispatchBatch[]>([])
const batchPage = ref(1)
const batchTotalPages = ref(0)
const batchTotal = ref(0)
const batchLoading = ref(false)
const batchError = ref('')
const isSystemAdmin = computed(() => currentUser.value?.role === 'system_admin')
const warehouses = ref<Warehouse[]>([])
const warehouseError = ref('')
const loadingWarehouses = ref(false)
const warehouseController = new AbortController()
const defaultFilters = { warehouse: 'all', businessDate: '', status: 'all' as BatchStatus | 'all' }
const filters = reactive({ ...defaultFilters })
const appliedFilters = ref({ ...defaultFilters })
let batchRequest: AbortController | undefined

async function fetchBatches(targetPage: number, requested: typeof defaultFilters) {
  batchRequest?.abort()
  const controller = new AbortController()
  batchRequest = controller
  batchLoading.value = true
  batchError.value = ''
  appliedFilters.value = { ...requested }
  const query = {
    page: targetPage,
    warehouseId: requested.warehouse === 'all' ? undefined : Number(requested.warehouse),
    businessDate: requested.businessDate || undefined,
    status: requested.status === 'all' ? undefined : requested.status,
  }
  try {
    let result = await listDispatchBatches(query, controller.signal)
    const lastPage = Math.max(1, result.totalPages)
    if (result.page > lastPage)
      result = await listDispatchBatches({ ...query, page: lastPage }, controller.signal)
    if (controller.signal.aborted) return
    batches.value = result.records
    batchPage.value = result.page
    batchTotalPages.value = result.totalPages
    batchTotal.value = result.total
    if (result.page !== targetPage) {
      void router.replace({
        name: 'Batches',
        query: { ...route.query, page: result.page > 1 ? String(result.page) : undefined },
      })
    }
  } catch (error) {
    if (!controller.signal.aborted) {
      batches.value = []
      batchTotal.value = 0
      batchTotalPages.value = 0
      batchError.value = errorMessage(error, t('无法加载配送批次。'))
    }
  } finally {
    if (batchRequest === controller) batchLoading.value = false
  }
}
function readListLocation() {
  const query = batchListQuery(route.query)
  return {
    page: /^[1-9]\d{0,8}$/.test(query.page ?? '') ? Number(query.page) : 1,
    warehouse:
      isSystemAdmin.value && /^[1-9]\d*$/.test(query.warehouseId ?? '')
        ? query.warehouseId!
        : 'all',
    businessDate: /^\d{4}-\d{2}-\d{2}$/.test(query.businessDate ?? '') ? query.businessDate! : '',
    status:
      query.status && Object.prototype.hasOwnProperty.call(batchStatuses, query.status)
        ? (query.status as BatchStatus)
        : ('all' as const),
  }
}

async function loadBatches(targetPage = batchPage.value, requested = appliedFilters.value) {
  const query = {
    ...route.query,
    page: targetPage > 1 ? String(targetPage) : undefined,
    warehouseId: requested.warehouse === 'all' ? undefined : requested.warehouse,
    businessDate: requested.businessDate || undefined,
    status: requested.status === 'all' ? undefined : requested.status,
  }
  const destination = { name: 'Batches', query }
  if (router.resolve(destination).fullPath === route.fullPath) {
    await fetchBatches(targetPage, requested)
  } else {
    await router.push(destination)
  }
}

watch(
  [() => JSON.stringify(batchListQuery(route.query)), locale],
  () => {
    const { page, ...selection } = readListLocation()
    Object.assign(filters, selection)
    void fetchBatches(page, selection)
  },
  { immediate: true },
)

function search() {
  void loadBatches(1, { ...filters })
}
function reset() {
  Object.assign(filters, defaultFilters)
  search()
}
async function loadWarehouses() {
  if (!isSystemAdmin.value || loadingWarehouses.value) return
  loadingWarehouses.value = true
  warehouseError.value = ''
  try {
    warehouses.value = await listAllWarehouses(warehouseController.signal)
  } catch (error) {
    if (!warehouseController.signal.aborted)
      warehouseError.value = errorMessage(error, t('无法加载仓库选项。'))
  } finally {
    loadingWarehouses.value = false
  }
}
onMounted(loadWarehouses)
onUnmounted(() => {
  batchRequest?.abort()
  warehouseController.abort()
})
watch(locale, loadWarehouses)

const planningHistoryOpen = ref(route.query.records === '1')
const planningJobs = ref<PlanningJob[]>([])
const planningPage = ref(1)
const planningTotalPages = ref(0)
const planningTotal = ref(0)
const loadingPlanningJobs = ref(false)
const planningLoadError = ref('')
let planningRequest: AbortController | undefined
let planningPollTimer: ReturnType<typeof setTimeout> | undefined

function stopPlanningPolling() {
  clearTimeout(planningPollTimer)
  planningRequest?.abort()
  planningRequest = undefined
}

async function loadPlanningJobs(targetPage = planningPage.value, background = false) {
  stopPlanningPolling()
  const current = new AbortController()
  planningRequest = current
  loadingPlanningJobs.value = !background
  planningLoadError.value = ''
  try {
    const result = await listPlanningJobs(targetPage, current.signal)
    if (current.signal.aborted) return
    planningJobs.value = result.records
    planningTotalPages.value = result.totalPages
    planningTotal.value = result.total
    planningPage.value = targetPage

    if (
      planningHistoryOpen.value &&
      planningJobs.value.some(({ status }) => status === 'queued' || status === 'running')
    ) {
      planningPollTimer = setTimeout(() => void loadPlanningJobs(targetPage, true), 3000)
    }
  } catch (error) {
    if (!current.signal.aborted) {
      planningJobs.value = []
      planningTotal.value = 0
      planningTotalPages.value = 0
      planningLoadError.value = errorMessage(error, t('无法加载规划记录。'))
    }
  } finally {
    if (planningRequest === current) loadingPlanningJobs.value = false
  }
}

watch(
  planningHistoryOpen,
  (visible) => {
    if (visible) void loadPlanningJobs(1)
    else stopPlanningPolling()
  },
  { immediate: true },
)
watch(locale, () => {
  if (planningHistoryOpen.value) void loadPlanningJobs(planningPage.value)
})
onUnmounted(stopPlanningPolling)
</script>

<template>
  <AdminLayout>
    <Dialog v-model:open="planningHistoryOpen">
      <PageBreadcrumb :page-title="t('批次管理')" />
      <ComponentCard :title="t('配送批次')">
        <template #header-actions>
          <DialogTrigger as-child
            ><Button>{{ t('规划记录') }}</Button></DialogTrigger
          >
        </template>
        <form class="flex flex-wrap items-end gap-3" @submit.prevent="search">
          <Field v-if="isSystemAdmin" class="w-full sm:w-48">
            <FieldLabel for="batch-warehouse">{{ t('发出仓库') }}</FieldLabel>
            <Select v-model="filters.warehouse" :disabled="batchLoading || loadingWarehouses">
              <SelectTrigger id="batch-warehouse"
                ><SelectValue>{{
                  filters.warehouse === 'all'
                    ? t('全部仓库')
                    : warehouses.find((item) => String(item.id) === filters.warehouse)?.name || '—'
                }}</SelectValue></SelectTrigger
              >
              <SelectContent>
                <SelectItem value="all">{{ t('全部仓库') }}</SelectItem>
                <SelectItem
                  v-for="warehouse in warehouses"
                  :key="warehouse.id"
                  :value="String(warehouse.id)"
                  >{{ warehouse.name }} · {{ warehouse.displayCode }}</SelectItem
                >
              </SelectContent>
            </Select>
          </Field>
          <Field class="w-full sm:w-48">
            <FieldLabel for="batch-date">{{ t('配送日期') }}</FieldLabel>
            <Input
              id="batch-date"
              v-model="filters.businessDate"
              type="date"
              :disabled="batchLoading"
            />
          </Field>
          <Field class="w-full sm:w-40">
            <FieldLabel for="batch-status">{{ t('状态') }}</FieldLabel>
            <Select v-model="filters.status" :disabled="batchLoading">
              <SelectTrigger id="batch-status"
                ><SelectValue>{{
                  filters.status === 'all' ? t('全部状态') : t(batchStatuses[filters.status].label)
                }}</SelectValue></SelectTrigger
              >
              <SelectContent>
                <SelectItem value="all">{{ t('全部状态') }}</SelectItem>
                <SelectItem v-for="(status, key) in batchStatuses" :key="key" :value="key">{{
                  t(status.label)
                }}</SelectItem>
              </SelectContent>
            </Select>
          </Field>
          <Button type="submit" :disabled="batchLoading">{{ t('查询') }}</Button>
          <Button variant="outline" :disabled="batchLoading" @click="reset">{{ t('重置') }}</Button>
        </form>
        <FeedbackNotice v-if="warehouseError" variant="destructive" :message="warehouseError" />
        <p v-if="batchLoading" role="status" class="text-sm text-gray-500 dark:text-gray-400">
          {{ t('正在加载…') }}
        </p>
        <FeedbackNotice v-if="batchError" variant="destructive" :message="batchError" />

        <div :class="listTableClasses.container" :aria-busy="batchLoading">
          <Table :class="listTableClasses.table">
            <TableHeader :class="listTableClasses.header">
              <TableRow class="whitespace-nowrap">
                <TableCell
                  v-for="column in batchColumns"
                  :key="column"
                  is-header
                  scope="col"
                  :class="listTableClasses.headerCell"
                >
                  {{ t(column) }}
                </TableCell>
              </TableRow>
            </TableHeader>
            <TableBody :class="listTableClasses.body">
              <EmptyTableRow
                v-if="!batches.length"
                :colspan="batchColumns.length"
                :loading="batchLoading"
              />
              <TableRow v-for="batch in batches" :key="batch.id" class="whitespace-nowrap">
                <TableCell :class="listTableClasses.cell" class="font-medium">{{
                  batch.batchNo
                }}</TableCell>
                <TableCell :class="listTableClasses.cell">{{
                  batch.warehouseName || '—'
                }}</TableCell>
                <TableCell :class="listTableClasses.cell">{{ batch.businessDate }}</TableCell>
                <TableCell :class="listTableClasses.cell">{{ batch.routeCount }}</TableCell>
                <TableCell :class="listTableClasses.cell">{{ batch.taskCount }}</TableCell>
                <TableCell :class="listTableClasses.cell"
                  ><Badge :color="batchStatuses[batch.status].color" size="sm">{{
                    t(batchStatuses[batch.status].label)
                  }}</Badge></TableCell
                >
                <TableCell :class="listTableClasses.cell"
                  ><Button as-child variant="outline" size="sm"
                    ><RouterLink
                      :to="{
                        name: 'BatchDetail',
                        params: { batchId: batch.id },
                        query: batchListQuery(route.query),
                      }"
                      >{{ t('查看详情') }}</RouterLink
                    ></Button
                  ></TableCell
                >
              </TableRow>
            </TableBody>
          </Table>
        </div>
        <div
          v-if="!batchError && !batchLoading"
          class="flex flex-wrap items-center justify-between gap-x-4 gap-y-2"
        >
          <p class="text-sm text-gray-500 dark:text-gray-400">
            {{ t('共') }} {{ batchTotal }} {{ t('条记录') }}
          </p>
          <Pagination
            v-if="batchTotalPages > 1"
            class="m-0 ms-auto w-auto"
            :aria-label="t('配送批次分页')"
          >
            <PaginationContent class="gap-3">
              <PaginationItem
                ><Button
                  variant="outline"
                  size="sm"
                  :disabled="batchLoading || batchPage <= 1"
                  @click="loadBatches(batchPage - 1)"
                  >{{ t('上一页') }}</Button
                ></PaginationItem
              >
              <PaginationItem class="text-sm text-gray-500 dark:text-gray-400"
                >{{ t('第') }} {{ batchPage }} / {{ batchTotalPages }} {{ t('页') }}</PaginationItem
              >
              <PaginationItem
                ><Button
                  variant="outline"
                  size="sm"
                  :disabled="batchLoading || batchPage >= batchTotalPages"
                  @click="loadBatches(batchPage + 1)"
                  >{{ t('下一页') }}</Button
                ></PaginationItem
              >
            </PaginationContent>
          </Pagination>
        </div>
      </ComponentCard>
      <DialogContent placement="right" :show-close-button="false">
        <DialogHeader class="flex-row items-center justify-between">
          <DialogTitle>{{ t('规划记录') }}</DialogTitle>
          <DialogDescription class="sr-only">{{ t('规划记录') }}</DialogDescription>
          <div class="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              :disabled="loadingPlanningJobs"
              @click="loadPlanningJobs()"
              >{{ t('刷新') }}
            </Button>
            <DialogClose as-child>
              <Button variant="ghost" size="icon-sm" :aria-label="t('关闭')">
                <XIcon aria-hidden="true" />
              </Button>
            </DialogClose>
          </div>
        </DialogHeader>

        <FeedbackNotice
          v-if="planningLoadError"
          variant="destructive"
          :message="planningLoadError"
        />
        <p
          v-if="loadingPlanningJobs"
          role="status"
          class="text-sm text-gray-500 dark:text-gray-400"
        >
          {{ t('正在加载…') }}
        </p>

        <div :class="listTableClasses.container" :aria-busy="loadingPlanningJobs">
          <Table :class="listTableClasses.table">
            <TableHeader :class="listTableClasses.header">
              <TableRow class="whitespace-nowrap">
                <TableCell is-header scope="col" :class="listTableClasses.headerCell"
                  >{{ t('作业') }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell"
                  >{{ t('发出仓库') }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell"
                  >{{ t('配送日期') }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell"
                  >{{ t('提交人') }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell"
                  >{{ t('提交时间') }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell"
                  >{{ t('任务数') }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell"
                  >{{ t('状态') }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell"
                  >{{ t('操作') }}
                </TableCell>
              </TableRow>
            </TableHeader>
            <TableBody :class="listTableClasses.body">
              <EmptyTableRow
                v-if="!planningJobs.length"
                :colspan="8"
                :loading="loadingPlanningJobs"
              />
              <TableRow v-for="job in planningJobs" :key="job.jobId">
                <TableCell :class="listTableClasses.cell" class="font-medium whitespace-nowrap"
                  >#{{ job.jobId }}
                </TableCell>
                <TableCell :class="listTableClasses.cell">{{ job.warehouseName || '—' }}</TableCell>
                <TableCell :class="listTableClasses.cell">{{ job.businessDate }}</TableCell>
                <TableCell :class="listTableClasses.cell"
                  >{{ job.requestedByName || '—' }}
                </TableCell>
                <TableCell :class="listTableClasses.cell" class="whitespace-nowrap"
                  >{{ formatTaskDateTime(job.createdAt) }}
                </TableCell>
                <TableCell :class="listTableClasses.cell">{{ job.taskCount }}</TableCell>
                <TableCell :class="listTableClasses.cell">
                  <Badge :color="planningStatusLabels[job.status].color" size="sm"
                    >{{ t(planningStatusLabels[job.status].label) }}
                  </Badge>
                </TableCell>
                <TableCell :class="listTableClasses.cell">
                  <Button
                    v-if="job.status === 'succeeded' || job.status === 'failed'"
                    as-child
                    variant="outline"
                    size="sm"
                  >
                    <RouterLink
                      :to="{
                        name: 'PlanningResult',
                        params: { jobId: job.jobId },
                        query: batchListQuery(route.query),
                      }"
                      >{{ t('查看结果') }}
                    </RouterLink>
                  </Button>
                </TableCell>
              </TableRow>
            </TableBody>
          </Table>
        </div>

        <div
          v-if="planningJobs.length && !planningLoadError"
          class="flex flex-wrap items-center justify-between gap-x-4 gap-y-2"
        >
          <p class="text-sm text-gray-500 dark:text-gray-400">
            {{ t('共') }} {{ planningTotal }} {{ t('条记录') }}
          </p>
          <Pagination
            v-if="planningTotalPages > 1"
            class="m-0 ms-auto w-auto"
            :aria-label="t('规划记录分页')"
          >
            <PaginationContent class="gap-3">
              <PaginationItem>
                <Button
                  variant="outline"
                  size="sm"
                  :disabled="loadingPlanningJobs || planningPage <= 1"
                  @click="loadPlanningJobs(planningPage - 1)"
                >
                  {{ t('上一页') }}
                </Button>
              </PaginationItem>
              <PaginationItem class="text-sm text-gray-500 dark:text-gray-400">
                {{ t('第') }} {{ planningPage }} / {{ planningTotalPages }} {{ t('页') }}
              </PaginationItem>
              <PaginationItem>
                <Button
                  variant="outline"
                  size="sm"
                  :disabled="loadingPlanningJobs || planningPage >= planningTotalPages"
                  @click="loadPlanningJobs(planningPage + 1)"
                >
                  {{ t('下一页') }}
                </Button>
              </PaginationItem>
            </PaginationContent>
          </Pagination>
        </div>
      </DialogContent>
    </Dialog>
  </AdminLayout>
</template>
