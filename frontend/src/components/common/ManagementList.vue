<script setup lang="ts" generic="T extends { id: number }">
import { t } from '@/i18n'
import { onMounted, onUnmounted, reactive, ref, shallowRef } from 'vue'
import { errorMessage } from '@/api/client'
import { roleLabels, type Role } from '@/api/session'
import type { Warehouse } from '@/api/warehouses'
import ComponentCard from './ComponentCard.vue'
import OperationNotice, { type OperationNoticeMessage } from './OperationNotice.vue'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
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

type Query = { page: number; keyword: string; enabled?: boolean; warehouseId?: number; role?: Role }
type Actions = {
  disabled: boolean
  saved: (message: string, created: boolean) => void
  failed: (message: string) => void
  refresh: () => void
}

const props = defineProps<{
  label: string
  keywordLabel: string
  columns: string[]
  warehouses?: Warehouse[]
  roles?: Role[]
  fetchPage: (
    query: Query,
    signal: AbortSignal,
  ) => Promise<{
    records: T[]
    total: number
    page: number
    totalPages: number
  }>
}>()

defineSlots<{
  create: (actions: Actions) => unknown
  row: (actions: Actions & { item: T }) => unknown
  warning?: () => unknown
}>()

const defaults = { keyword: '', status: 'all', warehouse: 'all', role: 'all' as Role | 'all' }
const filters = reactive({ ...defaults })
const appliedFilters = ref({ ...defaults })
const records = shallowRef<T[]>([])
const currentPage = ref(1)
const totalPages = ref(0)
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
const notice = ref<OperationNoticeMessage | null>(null)
const controller = new AbortController()

async function load(page = currentPage.value, requested = appliedFilters.value) {
  if (loading.value || controller.signal.aborted) return
  loading.value = true
  loadError.value = ''
  currentPage.value = page
  appliedFilters.value = requested

  const query = {
    page,
    keyword: requested.keyword.trim(),
    enabled: requested.status === 'all' ? undefined : requested.status === 'enabled',
    warehouseId: requested.warehouse === 'all' ? undefined : Number(requested.warehouse),
    role: requested.role === 'all' ? undefined : requested.role,
  }

  try {
    let result = await props.fetchPage(query, controller.signal)
    const lastPage = Math.max(1, result.totalPages)
    if (result.page > lastPage) {
      result = await props.fetchPage({ ...query, page: lastPage }, controller.signal)
    }
    records.value = result.records
    currentPage.value = result.page
    totalPages.value = result.totalPages
    total.value = result.total
  } catch (error) {
    if (!controller.signal.aborted) {
      loadError.value = errorMessage(error, t`无法加载${props.label}列表，请稍后重试。`)
    }
  } finally {
    loading.value = false
  }
}

function search() {
  void load(1, { ...filters })
}

function reset() {
  Object.assign(filters, defaults)
  search()
}

function saved(message: string, created: boolean) {
  if (controller.signal.aborted) return
  notice.value = { message, variant: 'success' }
  void load(created ? 1 : currentPage.value)
}

function failed(message: string) {
  if (!controller.signal.aborted) notice.value = { message, variant: 'destructive' }
}

function refresh() {
  void load()
}

onMounted(refresh)
onUnmounted(() => controller.abort())
</script>

<template>
  <OperationNotice v-model="notice" />
  <ComponentCard :title="t`${label}列表`">
    <div class="flex flex-wrap items-end justify-between gap-4">
      <form class="flex w-full flex-wrap items-end gap-3 sm:w-auto" @submit.prevent="search">
        <Field class="w-full sm:w-52">
          <FieldLabel for="management-keyword">{{ keywordLabel }}</FieldLabel>
          <Input
            id="management-keyword"
            v-model="filters.keyword"
            type="search"
            :placeholder="t`输入${keywordLabel}`"
            :disabled="loading"
          />
        </Field>
        <Field v-if="warehouses" class="w-full sm:w-48">
          <FieldLabel for="management-warehouse">{{ t('所属仓库') }}</FieldLabel>
          <Select v-model="filters.warehouse" :disabled="loading || !warehouses.length">
            <SelectTrigger id="management-warehouse"><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem value="all">{{ t('全部仓库') }}</SelectItem>
              <SelectItem
                v-for="warehouse in warehouses"
                :key="warehouse.id"
                :value="String(warehouse.id)"
              >
                {{ warehouse.name }} · {{ warehouse.displayCode }}
              </SelectItem>
            </SelectContent>
          </Select>
        </Field>
        <Field v-if="roles" class="w-full sm:w-36">
          <FieldLabel for="management-role">{{ t('角色') }}</FieldLabel>
          <Select v-model="filters.role" :disabled="loading">
            <SelectTrigger id="management-role"><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem value="all">{{ t('全部角色') }}</SelectItem>
              <SelectItem v-for="role in roles" :key="role" :value="role">
                {{ t(roleLabels[role]) }}
              </SelectItem>
            </SelectContent>
          </Select>
        </Field>
        <Field class="w-full sm:w-36">
          <FieldLabel for="management-status">{{ t('状态') }}</FieldLabel>
          <Select v-model="filters.status" :disabled="loading">
            <SelectTrigger id="management-status"><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem value="all">{{ t('全部状态') }}</SelectItem>
              <SelectItem value="enabled">{{ t('已启用') }}</SelectItem>
              <SelectItem value="disabled">{{ t('已停用') }}</SelectItem>
            </SelectContent>
          </Select>
        </Field>
        <Button type="submit" :disabled="loading">{{ t('查询') }}</Button>
        <Button variant="outline" :disabled="loading" @click="reset">{{ t('重置') }}</Button>
      </form>
      <slot name="create" :disabled="loading" :saved="saved" :failed="failed" :refresh="refresh" />
    </div>

    <slot name="warning" />
    <p v-if="loading" role="status" class="text-sm text-gray-500 dark:text-gray-400">
      {{ t`正在加载${label}…` }}
    </p>
    <Alert v-if="loadError" variant="destructive">
      <AlertDescription>{{ loadError }}</AlertDescription>
      <Button class="mt-2 w-fit" variant="outline" size="sm" @click="refresh">{{
        t('重新加载列表')
      }}</Button>
    </Alert>
    <p
      v-else-if="!loading && !records.length"
      class="py-6 text-center text-sm text-gray-500 dark:text-gray-400"
    >
      {{ t`暂无符合条件的${label}。` }}
    </p>

    <div
      v-if="records.length && !loadError"
      class="overflow-x-auto rounded-xl border border-gray-200 dark:border-gray-800"
      :aria-busy="loading"
    >
      <Table class="text-start text-sm text-gray-700 dark:text-gray-300">
        <TableHeader
          class="border-b border-gray-200 bg-gray-50 dark:border-gray-800 dark:bg-white/5"
        >
          <TableRow class="whitespace-nowrap">
            <TableCell
              v-for="column in columns"
              :key="column"
              is-header
              scope="col"
              class="px-4 py-3 text-start"
            >
              {{ t(column) }}
            </TableCell>
          </TableRow>
        </TableHeader>
        <TableBody class="divide-y divide-gray-100 dark:divide-gray-800">
          <TableRow v-for="item in records" :key="item.id">
            <slot
              name="row"
              :item="item"
              :disabled="loading"
              :saved="saved"
              :failed="failed"
              :refresh="refresh"
            />
          </TableRow>
        </TableBody>
      </Table>
    </div>

    <div
      v-if="!loadError && (!loading || totalPages > 1)"
      class="flex flex-wrap items-center justify-between gap-x-4 gap-y-2"
    >
      <p v-if="!loading" class="text-sm text-gray-500 dark:text-gray-400">
        {{ t('共') }} {{ total }} {{ t('条记录') }}
      </p>
      <Pagination
        v-if="totalPages > 1"
        class="m-0 ms-auto w-auto"
        :aria-label="t`${label}列表分页`"
      >
        <PaginationContent class="gap-3">
          <PaginationItem>
            <Button
              variant="outline"
              size="sm"
              :disabled="loading || currentPage <= 1"
              @click="load(currentPage - 1)"
              >{{ t('上一页') }}</Button
            >
          </PaginationItem>
          <PaginationItem class="text-sm text-gray-500 dark:text-gray-400"
            >{{ t('第') }} {{ currentPage }} / {{ totalPages }} {{ t('页') }}</PaginationItem
          >
          <PaginationItem>
            <Button
              variant="outline"
              size="sm"
              :disabled="loading || currentPage >= totalPages"
              @click="load(currentPage + 1)"
              >{{ t('下一页') }}</Button
            >
          </PaginationItem>
        </PaginationContent>
      </Pagination>
    </div>
  </ComponentCard>
</template>
