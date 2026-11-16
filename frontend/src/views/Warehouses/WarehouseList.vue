<script setup lang="ts">
import { t } from '@/i18n'
import { onMounted, onUnmounted, reactive, ref } from 'vue'
import { errorMessage } from '@/api/client'
import { listWarehouses, type Warehouse } from '@/api/warehouses'
import ComponentCard from '@/components/common/ComponentCard.vue'
import OperationNotice, {
  type OperationNoticeMessage,
} from '@/components/common/OperationNotice.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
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
import WarehouseDialog from '@/components/warehouses/WarehouseDialog.vue'

const defaultFilters = { name: '', status: 'all' }
const filters = reactive({ ...defaultFilters })
const appliedFilters = ref({ ...defaultFilters })
const warehouses = ref<Warehouse[]>([])
const currentPage = ref(1)
const totalPages = ref(0)
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
const notice = ref<OperationNoticeMessage | null>(null)
const controller = new AbortController()

async function loadWarehouses(page = currentPage.value, requestedFilters = appliedFilters.value) {
  if (loading.value || controller.signal.aborted) return

  loading.value = true
  loadError.value = ''
  currentPage.value = page
  appliedFilters.value = requestedFilters

  const query = {
    name: requestedFilters.name.trim(),
    enabled: requestedFilters.status === 'all' ? undefined : requestedFilters.status === 'enabled',
  }

  try {
    let result = await listWarehouses({ page, ...query }, controller.signal)
    const lastPage = Math.max(1, result.totalPages)
    if (result.page > lastPage) {
      result = await listWarehouses({ page: lastPage, ...query }, controller.signal)
    }

    warehouses.value = result.records
    currentPage.value = result.page
    totalPages.value = result.totalPages
    total.value = result.total
  } catch (error) {
    if (!controller.signal.aborted) {
      loadError.value = errorMessage(error, t('无法加载仓库列表，请稍后重试。'))
    }
  } finally {
    loading.value = false
  }
}

function search() {
  void loadWarehouses(1, { ...filters })
}

function resetFilters() {
  Object.assign(filters, defaultFilters)
  search()
}

function showFailure(message: string) {
  notice.value = { message, variant: 'destructive' }
}

function refreshAfterSave(message: string, created: boolean) {
  notice.value = { message, variant: 'success' }
  void loadWarehouses(created ? 1 : currentPage.value)
}

onMounted(() => loadWarehouses())
onUnmounted(() => controller.abort())
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('仓库管理')" />
    <OperationNotice v-model="notice" />

    <ComponentCard :title="t('仓库列表')">
      <div class="flex flex-wrap items-end justify-between gap-4">
        <form class="flex w-full flex-wrap items-end gap-3 sm:w-auto" @submit.prevent="search">
          <Field class="w-full sm:w-56">
            <FieldLabel for="warehouse-filter-name">{{ t('仓库名称') }}</FieldLabel>
            <Input
              id="warehouse-filter-name"
              v-model="filters.name"
              type="search"
              :placeholder="t('输入仓库名称')"
              :disabled="loading"
            />
          </Field>
          <Field class="w-full sm:w-36">
            <FieldLabel for="warehouse-filter-status">{{ t('仓库状态') }}</FieldLabel>
            <Select v-model="filters.status" :disabled="loading">
              <SelectTrigger id="warehouse-filter-status"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="all">{{ t('全部状态') }}</SelectItem>
                <SelectItem value="enabled">{{ t('已启用') }}</SelectItem>
                <SelectItem value="disabled">{{ t('已停用') }}</SelectItem>
              </SelectContent>
            </Select>
          </Field>
          <Button type="submit" :disabled="loading">{{ t('查询') }}</Button>
          <Button variant="outline" :disabled="loading" @click="resetFilters">{{
            t('重置')
          }}</Button>
        </form>

        <WarehouseDialog :disabled="loading" @saved="refreshAfterSave" @failed="showFailure" />
      </div>

      <p v-if="loading" role="status" class="text-sm text-gray-500 dark:text-gray-400">
        {{ t('正在加载仓库…') }}
      </p>

      <Alert v-if="loadError" variant="destructive">
        <AlertDescription>{{ loadError }}</AlertDescription>
        <Button class="mt-2 w-fit" variant="outline" size="sm" @click="loadWarehouses()">
          {{ t('重新加载列表') }}
        </Button>
      </Alert>
      <p
        v-else-if="!loading && !warehouses.length"
        class="py-6 text-center text-sm text-gray-500 dark:text-gray-400"
      >
        {{ t('暂无符合条件的仓库。') }}
      </p>

      <div
        v-if="warehouses.length && !loadError"
        class="overflow-x-auto rounded-xl border border-gray-200 dark:border-gray-800"
        :aria-busy="loading"
      >
        <Table class="text-start text-sm text-gray-700 dark:text-gray-300">
          <TableHeader
            class="border-b border-gray-200 bg-gray-50 dark:border-gray-800 dark:bg-white/5"
          >
            <TableRow class="whitespace-nowrap">
              <TableCell is-header scope="col" class="px-4 py-3 text-start">{{
                t('仓库编号')
              }}</TableCell>
              <TableCell is-header scope="col" class="px-4 py-3 text-start">{{
                t('仓库名称')
              }}</TableCell>
              <TableCell is-header scope="col" class="px-4 py-3 text-start">{{
                t('仓库地址')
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
            <TableRow v-for="warehouse in warehouses" :key="warehouse.id">
              <TableCell class="px-4 py-3 whitespace-nowrap">{{ warehouse.displayCode }}</TableCell>
              <TableCell class="min-w-32 px-4 py-3 font-medium wrap-break-word">{{
                warehouse.name
              }}</TableCell>
              <TableCell class="min-w-56 px-4 py-3 wrap-break-word">{{
                warehouse.address
              }}</TableCell>
              <TableCell class="px-4 py-3">
                <Badge :color="warehouse.enabled ? 'success' : 'gray'" size="sm">
                  {{ warehouse.enabled ? t('已启用') : t('已停用') }}
                </Badge>
              </TableCell>
              <TableCell class="px-4 py-3">
                <WarehouseDialog
                  :warehouse="warehouse"
                  :disabled="loading"
                  @saved="refreshAfterSave"
                  @failed="showFailure"
                  @refresh="loadWarehouses()"
                />
              </TableCell>
            </TableRow>
          </TableBody>
        </Table>
      </div>

      <div
        v-if="!loadError && (!loading || totalPages > 1)"
        class="flex flex-wrap items-center justify-between gap-x-4 gap-y-2"
      >
        <p v-if="!loading" class="text-sm text-gray-500 dark:text-gray-400">
          {{ t('共') }} {{ total }} {{ t('个仓库') }}
        </p>

        <Pagination
          v-if="totalPages > 1"
          class="m-0 ms-auto w-auto"
          :aria-label="t('仓库列表分页')"
        >
          <PaginationContent class="gap-3">
            <PaginationItem>
              <Button
                variant="outline"
                size="sm"
                :disabled="loading || currentPage <= 1"
                @click="loadWarehouses(currentPage - 1)"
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
                @click="loadWarehouses(currentPage + 1)"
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
