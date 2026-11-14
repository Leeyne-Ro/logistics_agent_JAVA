<script setup lang="ts">
import { t } from '@/i18n'
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { errorMessage } from '@/api/client'
import { currentUser } from '@/api/session'
import {
  createTask,
  listTasks,
  listTaskWarehouses,
  taskStatuses,
  type DeliveryTask,
  type TaskCreateValues,
  type TaskStatus,
  type WarehouseOption,
} from '@/api/tasks'
import ComponentCard from '@/components/common/ComponentCard.vue'
import OperationNotice, {
  type OperationNoticeMessage,
} from '@/components/common/OperationNotice.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import TaskDetailsDialog from '@/components/tasks/TaskDetailsDialog.vue'
import TaskForm from '@/components/tasks/TaskForm.vue'
import TaskImportDialog from '@/components/tasks/TaskImportDialog.vue'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import { Field, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Pagination, PaginationContent, PaginationItem } from '@/components/ui/pagination'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import { Table, TableBody, TableCell, TableHeader, TableRow } from '@/components/ui/table'
import { formatReceiveTime, formatServiceDuration } from '@/utils/taskTime'

const defaultFilters = { status: 'all' as TaskStatus | 'all', businessDate: '', warehouseId: 'all' }
const filters = reactive({ ...defaultFilters })
const appliedFilters = ref({ ...defaultFilters })
const tasks = ref<DeliveryTask[]>([])
const loading = ref(false)
const loadError = ref('')
const notice = ref<OperationNoticeMessage | null>(null)
const currentPage = ref(1)
const totalPages = ref(0)
const total = ref(0)
const controller = new AbortController()

const isSystemAdmin = computed(() => currentUser.value?.role === 'system_admin')
const warehouses = ref<WarehouseOption[]>([])
const loadingWarehouses = ref(false)
const warehouseError = ref('')
const enabledWarehouses = computed(() => warehouses.value.filter((warehouse) => warehouse.enabled))
const initialWarehouseId = computed(() =>
  enabledWarehouses.value.some(({ id }) => String(id) === appliedFilters.value.warehouseId)
    ? appliedFilters.value.warehouseId
    : undefined,
)

const selectedIds = ref(new Set<number>())
const selectAllState = computed(() => {
  if (!selectedIds.value.size) return false
  return selectedIds.value.size === tasks.value.length ? true : 'indeterminate'
})

const createOpen = ref(false)
const creating = ref(false)

async function loadWarehouses() {
  if (!isSystemAdmin.value || loadingWarehouses.value) return
  loadingWarehouses.value = true
  warehouseError.value = ''
  try {
    warehouses.value = await listTaskWarehouses(controller.signal)
  } catch (error) {
    if (!controller.signal.aborted) {
      warehouseError.value = errorMessage(error, t('无法加载仓库。'))
    }
  } finally {
    loadingWarehouses.value = false
  }
}

async function loadTasks(page = currentPage.value, requestedFilters = appliedFilters.value) {
  if (loading.value || controller.signal.aborted) return

  loading.value = true
  loadError.value = ''
  selectedIds.value = new Set()

  const query = {
    businessDate: requestedFilters.businessDate,
    status: requestedFilters.status === 'all' ? ('' as const) : requestedFilters.status,
    warehouseId:
      isSystemAdmin.value && requestedFilters.warehouseId !== 'all'
        ? Number(requestedFilters.warehouseId)
        : undefined,
  }

  try {
    let result = await listTasks({ page, ...query }, controller.signal)
    const lastPage = Math.max(1, result.totalPages)
    if (result.page > lastPage) {
      result = await listTasks({ page: lastPage, ...query }, controller.signal)
    }

    tasks.value = result.records
    currentPage.value = result.page
    totalPages.value = result.totalPages
    total.value = result.total
    appliedFilters.value = requestedFilters
  } catch (error) {
    if (!controller.signal.aborted) {
      loadError.value = errorMessage(error, t('无法加载配送任务，请稍后重试。'))
    }
  } finally {
    loading.value = false
  }
}

function showNotice(message: string, variant: 'success' | 'destructive' = 'success') {
  if (controller.signal.aborted) return
  notice.value = { message, variant }
}

function searchTasks() {
  void loadTasks(1, { ...filters })
}

function resetFilters() {
  Object.assign(filters, defaultFilters)
  searchTasks()
}

function setPageSelection(checked: boolean) {
  selectedIds.value = new Set(checked ? tasks.value.map(({ id }) => id) : [])
}

function setRowSelection(id: number, checked: boolean) {
  if (checked) selectedIds.value.add(id)
  else selectedIds.value.delete(id)
}

function setCreateOpen(open: boolean) {
  if (creating.value) return
  createOpen.value = open
}

async function saveNewTask(values: TaskCreateValues) {
  if (creating.value) return
  creating.value = true
  try {
    const task = await createTask(values)
    createOpen.value = false
    showNotice(t`任务 ${task.displayCode} 已新增。`)
    await loadTasks(1)
  } catch (error) {
    showNotice(errorMessage(error, t('新增配送任务失败。')), 'destructive')
  } finally {
    creating.value = false
  }
}

function refreshAfterChange(message: string) {
  showNotice(message)
  void loadTasks()
}

function refreshAfterImport(count: number) {
  showNotice(t`已导入 ${count} 条配送任务。`)
  void loadTasks(1)
}

onMounted(() => {
  void loadTasks()
  void loadWarehouses()
})
onUnmounted(() => controller.abort())
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('配送任务')" />

    <OperationNotice v-model="notice" />

    <ComponentCard :title="t('任务列表')">
      <div class="flex flex-wrap items-end justify-between gap-4">
        <form class="flex flex-wrap items-end gap-3" @submit.prevent="searchTasks">
          <Field v-if="isSystemAdmin" class="w-full sm:w-48">
            <FieldLabel for="task-warehouse">{{ t('发出仓库') }}</FieldLabel>
            <Select
              v-model="filters.warehouseId"
              :disabled="loading || loadingWarehouses || !!warehouseError"
            >
              <SelectTrigger id="task-warehouse"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="all">{{ t('全部仓库') }}</SelectItem>
                <SelectItem
                  v-for="warehouse in warehouses"
                  :key="warehouse.id"
                  :value="String(warehouse.id)"
                >
                  {{ warehouse.name }}{{ warehouse.enabled ? '' : t('（已停用）') }}
                </SelectItem>
              </SelectContent>
            </Select>
          </Field>
          <Field class="w-full sm:w-36">
            <FieldLabel for="task-status">{{ t('任务状态') }}</FieldLabel>
            <Select v-model="filters.status" :disabled="loading">
              <SelectTrigger id="task-status"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="all">{{ t('全部状态') }}</SelectItem>
                <SelectItem v-for="(status, code) in taskStatuses" :key="code" :value="code">
                  {{ t(status.label) }}
                </SelectItem>
              </SelectContent>
            </Select>
          </Field>
          <Field class="w-full sm:w-44">
            <FieldLabel for="business-date">{{ t('配送日期') }}</FieldLabel>
            <Input
              id="business-date"
              v-model="filters.businessDate"
              type="date"
              :disabled="loading"
            />
          </Field>
          <Button type="submit" :disabled="loading">{{ t('查询') }}</Button>
          <Button variant="outline" :disabled="loading" @click="resetFilters">{{
            t('重置')
          }}</Button>
        </form>

        <div class="flex flex-wrap items-center gap-2">
          <TaskImportDialog
            :disabled="loading || loadingWarehouses || !!warehouseError"
            :warehouses="enabledWarehouses"
            :initial-warehouse-id="initialWarehouseId"
            @imported="refreshAfterImport"
          />
          <Dialog :open="createOpen" @update:open="setCreateOpen">
            <DialogTrigger as-child>
              <Button :disabled="loading || creating || loadingWarehouses || !!warehouseError">
                {{ t('新增任务') }}
              </Button>
            </DialogTrigger>
            <DialogContent class="max-h-[calc(100dvh-2rem)] overflow-y-auto sm:max-w-2xl">
              <DialogHeader class="pe-8">
                <DialogTitle>{{ t('新增配送任务') }}</DialogTitle>
                <DialogDescription>{{ t('填写收货门店、配送日期和货物信息。') }}</DialogDescription>
              </DialogHeader>
              <TaskForm
                :warehouses="enabledWarehouses"
                :initial-warehouse-id="initialWarehouseId"
                :initial-business-date="appliedFilters.businessDate"
                :busy="creating"
                @submit="saveNewTask"
                @close="setCreateOpen(false)"
              />
            </DialogContent>
          </Dialog>
        </div>
      </div>

      <Alert v-if="warehouseError" variant="destructive">
        <AlertDescription>{{ warehouseError }}</AlertDescription>
        <Button size="sm" variant="outline" class="mt-2 w-fit" @click="loadWarehouses">{{
          t('重试加载仓库')
        }}</Button>
      </Alert>

      <p v-if="loading" role="status" class="text-sm text-gray-500 dark:text-gray-400">
        {{ t('正在加载配送任务…') }}
      </p>

      <Alert v-if="loadError" variant="destructive">
        <AlertDescription>{{ loadError }}</AlertDescription>
        <Button size="sm" variant="outline" class="mt-2 w-fit" @click="loadTasks()">{{
          t('重新加载列表')
        }}</Button>
      </Alert>

      <p
        v-if="!tasks.length && !loading && !loadError"
        class="py-6 text-center text-sm text-gray-500 dark:text-gray-400"
      >
        {{ t('暂无符合条件的配送任务。') }}
      </p>

      <div
        v-if="tasks.length"
        class="overflow-x-auto rounded-xl border border-gray-200 dark:border-gray-800"
        :aria-busy="loading"
      >
        <Table class="text-start text-sm text-gray-700 dark:text-gray-300">
          <TableHeader
            class="border-b border-gray-200 bg-gray-50 dark:border-gray-800 dark:bg-white/5"
          >
            <TableRow class="whitespace-nowrap">
              <TableCell is-header scope="col" class="px-4 py-3">
                <Checkbox
                  :aria-label="t('选择当前页所有任务')"
                  :model-value="selectAllState"
                  :disabled="loading || !!loadError"
                  @change="setPageSelection"
                />
              </TableCell>
              <TableCell is-header scope="col" class="px-4 py-3 text-start">{{
                t('任务编号')
              }}</TableCell>
              <TableCell v-if="isSystemAdmin" is-header scope="col" class="px-4 py-3 text-start">{{
                t('发出仓库')
              }}</TableCell>
              <TableCell is-header scope="col" class="px-4 py-3 text-start">{{
                t('配送日期')
              }}</TableCell>
              <TableCell is-header scope="col" class="px-4 py-3 text-start">{{
                t('收货门店')
              }}</TableCell>
              <TableCell is-header scope="col" class="px-4 py-3 text-start">{{
                t('重量 / 体积')
              }}</TableCell>
              <TableCell is-header scope="col" class="px-4 py-3 text-start">{{
                t('收货时间段')
              }}</TableCell>
              <TableCell is-header scope="col" class="px-4 py-3 text-start">{{
                t('服务时长')
              }}</TableCell>
              <TableCell is-header scope="col" class="px-4 py-3 text-start">{{
                t('状态')
              }}</TableCell>
              <TableCell is-header scope="col" class="px-4 py-3 text-start">{{
                t('操作')
              }}</TableCell>
            </TableRow>
          </TableHeader>
          <TableBody class="divide-y divide-gray-100 dark:divide-gray-800">
            <TableRow
              v-for="task in tasks"
              :key="task.id"
              :class="{ 'bg-brand-25 dark:bg-brand-500/10': selectedIds.has(task.id) }"
            >
              <TableCell class="px-4 py-3">
                <Checkbox
                  :aria-label="t`选择任务 ${task.displayCode}`"
                  :model-value="selectedIds.has(task.id)"
                  :disabled="loading || !!loadError"
                  @change="setRowSelection(task.id, $event)"
                />
              </TableCell>
              <TableCell class="px-4 py-3 font-medium whitespace-nowrap">{{
                task.displayCode
              }}</TableCell>
              <TableCell v-if="isSystemAdmin" class="px-4 py-3">{{
                task.warehouseName || '—'
              }}</TableCell>
              <TableCell class="px-4 py-3 whitespace-nowrap">{{ task.businessDate }}</TableCell>
              <TableCell class="px-4 py-3">{{ task.storeNameSnapshot }}</TableCell>
              <TableCell class="px-4 py-3 whitespace-nowrap"
                >{{ task.weightKg }} kg / {{ task.volumeM3 }} m³</TableCell
              >
              <TableCell class="px-4 py-3 whitespace-nowrap">
                {{ formatReceiveTime(task.receiveWindowStart) }}–{{
                  formatReceiveTime(task.receiveWindowEnd)
                }}
              </TableCell>
              <TableCell class="px-4 py-3 whitespace-nowrap">{{
                formatServiceDuration(task.serviceDurationSeconds)
              }}</TableCell>
              <TableCell class="px-4 py-3">
                <Badge :color="taskStatuses[task.status].color" size="sm">{{
                  t(taskStatuses[task.status].label)
                }}</Badge>
              </TableCell>
              <TableCell class="px-4 py-3">
                <TaskDetailsDialog
                  :task="task"
                  :disabled="loading || !!loadError"
                  @changed="refreshAfterChange"
                  @failed="showNotice($event, 'destructive')"
                  @refresh="loadTasks()"
                />
              </TableCell>
            </TableRow>
          </TableBody>
        </Table>
      </div>

      <div
        v-if="!loading || totalPages > 1"
        class="flex flex-wrap items-center justify-between gap-x-4 gap-y-2"
      >
        <div
          v-if="!loading"
          class="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm text-gray-500 dark:text-gray-400"
        >
          <span>{{ t('共') }} {{ total }} {{ t('条任务') }}</span>
          <span v-if="selectedIds.size" role="status"
            >{{ t('当前页已选') }} {{ selectedIds.size }} {{ t('条') }}</span
          >
        </div>

        <Pagination
          v-if="totalPages > 1"
          class="m-0 ms-auto w-auto"
          :aria-label="t('配送任务分页')"
        >
          <PaginationContent class="gap-3">
            <PaginationItem>
              <Button
                variant="outline"
                size="sm"
                :disabled="loading || currentPage <= 1"
                @click="loadTasks(currentPage - 1)"
              >
                {{ t('上一页') }}
              </Button>
            </PaginationItem>
            <PaginationItem class="text-sm text-gray-500 dark:text-gray-400">
              {{ t('第') }} {{ currentPage }} / {{ totalPages }} {{ t('页') }}
            </PaginationItem>
            <PaginationItem>
              <Button
                variant="outline"
                size="sm"
                :disabled="loading || currentPage >= totalPages"
                @click="loadTasks(currentPage + 1)"
              >
                {{ t('下一页') }}
              </Button>
            </PaginationItem>
          </PaginationContent>
        </Pagination>
      </div>
    </ComponentCard>
  </AdminLayout>
</template>
