<script setup lang="ts">
import { computed, onUnmounted, ref, shallowRef, watch } from 'vue'
import { errorMessage } from '@/api/client'
import { currentUser } from '@/api/session'
import {
  confirmTaskImport,
  previewTaskImport,
  taskImportTemplateUrl,
  type TaskImportConfirmation,
  type TaskImportPreview,
} from '@/api/taskImport'
import type { WarehouseOption } from '@/api/tasks'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import { Field, FieldDescription, FieldLabel } from '@/components/ui/field'
import { FileInput } from '@/components/ui/file-input'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import { Table, TableBody, TableCell, TableHeader, TableRow } from '@/components/ui/table'
import { t } from '@/i18n'

const props = defineProps<{
  disabled: boolean
  warehouses: WarehouseOption[]
  initialWarehouseId?: string
}>()
const emit = defineEmits<{ imported: [count: number] }>()

const fieldLabels: Record<string, string> = {
  externalTaskNo: '外部任务编号',
  storeCode: '门店编号',
  businessDate: '配送日期',
  weightKg: '重量（kg）',
  volumeM3: '体积（m³）',
  receiveWindowStart: '收货开始（北京时间）',
  receiveWindowEnd: '收货结束（北京时间）',
  serviceDurationSeconds: '服务时长（秒）',
  remark: '备注',
}

const open = ref(false)
const file = shallowRef<File | null>(null)
const warehouseId = ref('')
const work = ref<'preview' | 'confirm' | null>(null)
const error = ref('')
const preview = shallowRef<TaskImportPreview | null>(null)
const rejected = shallowRef<TaskImportConfirmation | null>(null)
const errorPage = ref(1)
const errorsPerPage = 20
const controller = new AbortController()

const selectWarehouse = computed(() => currentUser.value?.role === 'system_admin')
const targetWarehouse = computed(() =>
  props.warehouses.find(({ id }) => String(id) === warehouseId.value),
)
const busy = computed(() => work.value !== null)
const canPreview = computed(() => file.value && (!selectWarehouse.value || targetWarehouse.value))
const canConfirm = computed(
  () => canPreview.value && preview.value?.canImport && !preview.value.errors.length,
)
const rowErrors = computed(() => rejected.value?.errors ?? preview.value?.errors ?? [])
const errorPages = computed(() => Math.ceil(rowErrors.value.length / errorsPerPage))
const visibleErrors = computed(() => {
  const start = (errorPage.value - 1) * errorsPerPage
  return rowErrors.value.slice(start, start + errorsPerPage)
})

function clearResult() {
  error.value = ''
  preview.value = null
  rejected.value = null
  errorPage.value = 1
}

watch(warehouseId, clearResult, { flush: 'sync' })

function setOpen(next: boolean) {
  if (busy.value) return
  if (next) {
    warehouseId.value = props.initialWarehouseId ?? ''
    file.value = null
    clearResult()
  }
  open.value = next
}

function selectFile(event: Event) {
  clearResult()
  const input = event.target as HTMLInputElement
  const selected = input.files?.[0]
  file.value = null
  if (!selected) return
  if (!selected.name.toLowerCase().endsWith('.csv') || selected.size === 0) {
    input.value = ''
    error.value = t('请选择非空的 CSV 文件。')
    return
  }
  file.value = selected
}

async function checkFile() {
  if (!file.value || !canPreview.value || busy.value) return
  clearResult()
  work.value = 'preview'
  try {
    preview.value = await previewTaskImport(
      file.value,
      targetWarehouse.value?.id,
      controller.signal,
    )
  } catch (cause) {
    if (!controller.signal.aborted) {
      error.value = errorMessage(cause, t('预检失败，请稍后重试。'))
    }
  } finally {
    work.value = null
  }
}

async function importFile() {
  if (!file.value || !canConfirm.value || busy.value) return
  clearResult()
  work.value = 'confirm'
  try {
    const result = await confirmTaskImport(file.value, targetWarehouse.value?.id)
    if (result.errors.length) {
      rejected.value = result
      return
    }
    open.value = false
    emit('imported', result.importedRows)
  } catch (cause) {
    error.value = errorMessage(cause, t('导入未能确认，请重新预检后再试。'))
  } finally {
    work.value = null
  }
}

onUnmounted(() => controller.abort())
</script>

<template>
  <Dialog :open="open" @update:open="setOpen">
    <DialogTrigger as-child>
      <Button variant="outline" :disabled="disabled">{{ t('CSV 导入') }}</Button>
    </DialogTrigger>
    <DialogContent class="max-h-[calc(100dvh-2rem)] overflow-y-auto sm:max-w-3xl">
      <DialogHeader class="pe-8">
        <DialogTitle>{{ t('CSV 批量导入任务') }}</DialogTitle>
        <DialogDescription>
          {{ t('下载模板并填写任务，上传预检通过后再确认导入。') }}
        </DialogDescription>
      </DialogHeader>

      <form v-if="open" class="min-w-0 space-y-4" @submit.prevent="checkFile">
        <div
          class="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-gray-200 bg-gray-50 p-3 dark:border-gray-800 dark:bg-white/5"
        >
          <p class="text-gray-600 dark:text-gray-300">
            {{ t('每份文件对应一个仓库，请使用 UTF-8 编码。') }}
          </p>
          <Button as-child variant="outline" size="sm">
            <a :href="taskImportTemplateUrl" download="delivery-task-import.csv">
              {{ t('下载 CSV 模板') }}
            </a>
          </Button>
        </div>

        <div class="grid items-start gap-4 sm:grid-cols-2">
          <Field v-if="selectWarehouse">
            <FieldLabel for="task-import-warehouse">{{ t('发出仓库') }}</FieldLabel>
            <Select v-model="warehouseId" :disabled="busy || !warehouses.length">
              <SelectTrigger id="task-import-warehouse">
                <SelectValue :placeholder="t('请选择启用仓库')" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem
                  v-for="warehouse in warehouses"
                  :key="warehouse.id"
                  :value="String(warehouse.id)"
                >
                  {{ warehouse.name }} · {{ warehouse.displayCode }}
                </SelectItem>
              </SelectContent>
            </Select>
            <FieldDescription v-if="!warehouses.length">{{
              t('当前没有启用仓库。')
            }}</FieldDescription>
          </Field>
          <div v-else class="space-y-2">
            <p class="font-medium text-gray-700 dark:text-gray-300">{{ t('发出仓库') }}</p>
            <p>{{ currentUser?.warehouseName || '—' }}</p>
          </div>
          <Field>
            <FieldLabel for="task-import-file">{{ t('CSV 文件') }}</FieldLabel>
            <FileInput
              id="task-import-file"
              accept=".csv,text/csv"
              :disabled="busy"
              @change="selectFile"
            />
          </Field>
        </div>

        <Alert v-if="error" variant="destructive">
          <AlertDescription>{{ error }}</AlertDescription>
        </Alert>
        <Alert v-if="preview?.canImport" variant="success">
          <AlertDescription>
            {{ t`预检通过，${preview.validRows} 条任务可导入。请确认后提交。` }}
          </AlertDescription>
        </Alert>
        <Alert v-else-if="preview" variant="warning">
          <AlertDescription>
            {{
              t`共 ${preview.totalRows} 条记录，${preview.validRows} 条通过预检。请修正下列问题后重新上传。`
            }}
          </AlertDescription>
        </Alert>
        <Alert v-if="rejected" variant="destructive">
          <AlertDescription>
            {{ t('确认时发现校验问题，本次未导入任何任务。请修正后重新预检。') }}
          </AlertDescription>
        </Alert>

        <section v-if="rowErrors.length" class="min-w-0 space-y-2" :aria-label="t('校验问题')">
          <div
            class="max-h-64 overflow-auto rounded-xl border border-gray-200 dark:border-gray-800"
          >
            <Table class="text-start text-sm text-gray-700 dark:text-gray-300">
              <TableHeader class="sticky top-0 bg-gray-50 dark:bg-gray-900">
                <TableRow>
                  <TableCell is-header scope="col" class="px-3 py-2 text-start whitespace-nowrap">{{
                    t('记录号')
                  }}</TableCell>
                  <TableCell is-header scope="col" class="px-3 py-2 text-start">{{
                    t('字段')
                  }}</TableCell>
                  <TableCell is-header scope="col" class="px-3 py-2 text-start">{{
                    t('原因')
                  }}</TableCell>
                </TableRow>
              </TableHeader>
              <TableBody class="divide-y divide-gray-100 dark:divide-gray-800">
                <TableRow v-for="(issue, index) in visibleErrors" :key="index">
                  <TableCell class="px-3 py-2 align-top">{{ issue.rowNumber }}</TableCell>
                  <TableCell class="px-3 py-2 align-top">
                    {{ t(fieldLabels[issue.field] ?? issue.field) }}
                    <code
                      v-if="fieldLabels[issue.field]"
                      class="block text-xs text-gray-500 dark:text-gray-400"
                      >{{ issue.field }}</code
                    >
                  </TableCell>
                  <TableCell class="px-3 py-2 align-top">{{ issue.message }}</TableCell>
                </TableRow>
              </TableBody>
            </Table>
          </div>
          <div
            class="flex flex-wrap items-center justify-between gap-2 text-xs text-gray-500 dark:text-gray-400"
          >
            <span>{{ t`共 ${rowErrors.length} 项校验问题` }}</span>
            <div v-if="errorPages > 1" class="flex items-center gap-2">
              <Button
                size="xs"
                variant="outline"
                :disabled="errorPage === 1"
                @click="errorPage--"
                >{{ t('上一页') }}</Button
              >
              <span>{{ errorPage }} / {{ errorPages }}</span>
              <Button
                size="xs"
                variant="outline"
                :disabled="errorPage >= errorPages"
                @click="errorPage++"
                >{{ t('下一页') }}</Button
              >
            </div>
          </div>
        </section>

        <DialogFooter>
          <DialogClose as-child>
            <Button variant="ghost" :disabled="busy">{{ t('关闭') }}</Button>
          </DialogClose>
          <Button type="submit" variant="outline" :disabled="!canPreview || busy">
            {{ work === 'preview' ? t('正在预检…') : t('预检文件') }}
          </Button>
          <Button :disabled="!canConfirm || busy" @click="importFile">
            {{ work === 'confirm' ? t('正在导入…') : t('确认导入') }}
          </Button>
        </DialogFooter>
      </form>
    </DialogContent>
  </Dialog>
</template>
