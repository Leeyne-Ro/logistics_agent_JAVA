<script setup lang="ts">
import { t } from '@/i18n'
import FeedbackNotice from '@/components/common/FeedbackNotice.vue'
import { computed, reactive, ref } from 'vue'
import { ApiError, errorMessage } from '@/api/client'
import {
  createWarehouse,
  updateWarehouse,
  updateWarehouseStatus,
  type Warehouse,
  type WarehouseValues,
} from '@/api/warehouses'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import { Field, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Textarea } from '@/components/ui/textarea'

const props = defineProps<{ warehouse?: Warehouse; disabled: boolean }>()
const emit = defineEmits<{
  saved: [message: string, created: boolean]
  failed: [message: string]
  refresh: []
}>()

const warehouseDialogOpen = ref(false)
const submittingWarehouse = ref(false)
const mode = ref<'details' | 'form' | 'status'>('details')
const hasVersionConflict = ref(false)
const hasSubmitted = ref(false)
const form = reactive({
  name: '',
  address: '',
  longitude: '' as string | number,
  latitude: '' as string | number,
  remark: '',
})

const isNameInvalid = computed(() => hasSubmitted.value && !form.name.trim())
const isAddressInvalid = computed(() => hasSubmitted.value && !form.address.trim())
const statusAction = computed(() => (props.warehouse?.enabled ? t('停用') : t('启用')))
const title = computed(() => {
  if (mode.value === 'status') return t`${statusAction.value}仓库`
  if (mode.value === 'form') return props.warehouse ? t('编辑仓库') : t('新增仓库')
  return t('仓库详情')
})

function openForm() {
  const warehouse = props.warehouse
  form.name = warehouse?.name ?? ''
  form.address = warehouse?.address ?? ''
  form.longitude = warehouse?.longitude ?? ''
  form.latitude = warehouse?.latitude ?? ''
  form.remark = warehouse?.remark ?? ''
  hasSubmitted.value = false
  mode.value = 'form'
}

function setOpen(value: boolean) {
  if (submittingWarehouse.value) return
  if (value) {
    hasVersionConflict.value = false
    if (props.warehouse) mode.value = 'details'
    else openForm()
  }
  warehouseDialogOpen.value = value
}

async function runWarehouseAction(
  action: () => Promise<Warehouse>,
  message: string,
  fallback: string,
  created = false,
) {
  if (submittingWarehouse.value || hasVersionConflict.value) return
  submittingWarehouse.value = true

  try {
    await action()
    warehouseDialogOpen.value = false
    emit('saved', message, created)
  } catch (error) {
    hasVersionConflict.value = error instanceof ApiError && error.code === 'DATA_VERSION_CONFLICT'
    emit('failed', errorMessage(error, fallback))
  } finally {
    submittingWarehouse.value = false
  }
}

function save() {
  hasSubmitted.value = true
  if (isNameInvalid.value || isAddressInvalid.value) return

  const values: WarehouseValues = {
    name: form.name.trim(),
    address: form.address.trim(),
    longitude: Number(form.longitude),
    latitude: Number(form.latitude),
    remark: form.remark || null,
  }

  const warehouse = props.warehouse
  if (!warehouse) {
    return runWarehouseAction(
      () => createWarehouse(values),
      t('仓库已新增，当前为停用状态。'),
      t('新增仓库失败。'),
      true,
    )
  }
  return runWarehouseAction(
    () => updateWarehouse(warehouse.id, warehouse.version, values),
    t('仓库资料已保存。'),
    t('保存仓库失败。'),
  )
}

function confirmStatus() {
  const warehouse = props.warehouse
  if (!warehouse) return
  const actionLabel = statusAction.value
  return runWarehouseAction(
    () => updateWarehouseStatus(warehouse.id, warehouse.version, !warehouse.enabled),
    t`仓库已${actionLabel}。`,
    t`${actionLabel}仓库失败。`,
  )
}

function goBack() {
  if (props.warehouse) mode.value = 'details'
  else setOpen(false)
}

function refresh() {
  warehouseDialogOpen.value = false
  emit('refresh')
}
</script>

<template>
  <Dialog :open="warehouseDialogOpen" @update:open="setOpen">
    <DialogTrigger as-child>
      <Button
        v-if="warehouse"
        variant="outline"
        size="sm"
        :disabled="disabled"
        :aria-label="t`查看仓库 ${warehouse.name} 的详情`"
      >
        {{ t('详情') }}
      </Button>
      <Button v-else :disabled="disabled">{{ t('新增仓库') }}</Button>
    </DialogTrigger>

    <DialogContent class="max-h-[calc(100dvh-2rem)] overflow-y-auto sm:max-w-xl">
      <DialogHeader class="pe-8">
        <DialogTitle>{{ title }}</DialogTitle>
        <DialogDescription>
          {{ warehouse?.displayCode || t('新建仓库默认为停用，配置启用的仓库管理员后即可启用。') }}
        </DialogDescription>
      </DialogHeader>

      <form v-if="mode === 'form'" class="space-y-4" @submit.prevent="save">
        <Field>
          <FieldLabel for="warehouse-name">{{ t('仓库名称') }}</FieldLabel>
          <Input
            id="warehouse-name"
            v-model="form.name"
            required
            maxlength="100"
            :disabled="submittingWarehouse"
            :aria-invalid="isNameInvalid || undefined"
            :aria-describedby="isNameInvalid ? 'warehouse-name-error' : undefined"
          />
          <FieldError v-if="isNameInvalid" id="warehouse-name-error" class="text-xs">{{
            t('请输入仓库名称。')
          }}</FieldError>
        </Field>
        <Field>
          <FieldLabel for="warehouse-address">{{ t('仓库地址') }}</FieldLabel>
          <Input
            id="warehouse-address"
            v-model="form.address"
            required
            maxlength="255"
            :disabled="submittingWarehouse"
            :aria-invalid="isAddressInvalid || undefined"
            :aria-describedby="isAddressInvalid ? 'warehouse-address-error' : undefined"
          />
          <FieldError v-if="isAddressInvalid" id="warehouse-address-error" class="text-xs">{{
            t('请输入仓库地址。')
          }}</FieldError>
        </Field>
        <div class="grid gap-4 sm:grid-cols-2">
          <Field>
            <FieldLabel for="warehouse-longitude">{{ t('经度（GCJ-02）') }}</FieldLabel>
            <Input
              id="warehouse-longitude"
              v-model="form.longitude"
              type="number"
              min="-180"
              max="180"
              step="0.0000001"
              required
              :disabled="submittingWarehouse"
            />
          </Field>
          <Field>
            <FieldLabel for="warehouse-latitude">{{ t('纬度（GCJ-02）') }}</FieldLabel>
            <Input
              id="warehouse-latitude"
              v-model="form.latitude"
              type="number"
              min="-90"
              max="90"
              step="0.0000001"
              required
              :disabled="submittingWarehouse"
            />
          </Field>
        </div>
        <Field>
          <FieldLabel for="warehouse-remark">{{ t('备注（选填）') }}</FieldLabel>
          <Textarea
            id="warehouse-remark"
            v-model="form.remark"
            maxlength="500"
            :disabled="submittingWarehouse"
          />
        </Field>
        <DialogFooter v-if="!hasVersionConflict">
          <Button variant="outline" :disabled="submittingWarehouse" @click="goBack">{{
            t('返回')
          }}</Button>
          <Button type="submit" :disabled="submittingWarehouse">{{
            submittingWarehouse ? t('保存中…') : t('保存仓库')
          }}</Button>
        </DialogFooter>
      </form>

      <template v-else-if="warehouse && mode === 'details'">
        <dl class="grid gap-4 sm:grid-cols-2">
          <div>
            <dt class="text-gray-500 dark:text-gray-400">{{ t('仓库名称') }}</dt>
            <dd class="wrap-break-word">{{ warehouse.name }}</dd>
          </div>
          <div>
            <dt class="text-gray-500 dark:text-gray-400">{{ t('状态') }}</dt>
            <dd>
              <Badge :color="warehouse.enabled ? 'success' : 'gray'" size="sm">
                {{ warehouse.enabled ? t('已启用') : t('已停用') }}
              </Badge>
            </dd>
          </div>
          <div class="sm:col-span-2">
            <dt class="text-gray-500 dark:text-gray-400">{{ t('仓库地址') }}</dt>
            <dd class="wrap-break-word">{{ warehouse.address }}</dd>
          </div>
          <div>
            <dt class="text-gray-500 dark:text-gray-400">{{ t('经度（GCJ-02）') }}</dt>
            <dd>{{ warehouse.longitude }}</dd>
          </div>
          <div>
            <dt class="text-gray-500 dark:text-gray-400">{{ t('纬度（GCJ-02）') }}</dt>
            <dd>{{ warehouse.latitude }}</dd>
          </div>
          <div class="sm:col-span-2">
            <dt class="text-gray-500 dark:text-gray-400">{{ t('备注') }}</dt>
            <dd class="wrap-break-word whitespace-pre-wrap">{{ warehouse.remark || '—' }}</dd>
          </div>
        </dl>
        <DialogFooter>
          <Button variant="outline" @click="mode = 'status'">{{ t`${statusAction}仓库` }}</Button>
          <Button @click="openForm">{{ t('编辑资料') }}</Button>
        </DialogFooter>
      </template>

      <form v-else-if="warehouse" class="space-y-4" @submit.prevent="confirmStatus">
        <p class="wrap-break-word">{{ t`确认${statusAction}「${warehouse.name}」？` }}</p>
        <p class="text-gray-500 dark:text-gray-400">
          {{
            warehouse.enabled
              ? t('停用后，该仓库将无法用于新增配送任务。')
              : t('启用前需要至少一名已启用的仓库管理员。')
          }}
        </p>
        <DialogFooter v-if="!hasVersionConflict">
          <Button variant="outline" :disabled="submittingWarehouse" @click="goBack">{{
            t('返回')
          }}</Button>
          <Button
            type="submit"
            :variant="warehouse.enabled ? 'destructive' : 'default'"
            :disabled="submittingWarehouse"
          >
            {{ submittingWarehouse ? t('提交中…') : t`确认${statusAction}` }}
          </Button>
        </DialogFooter>
      </form>

      <div v-if="hasVersionConflict" class="space-y-2">
        <FeedbackNotice :message="t('仓库资料已更新，请刷新列表后再操作。')" />
        <Button variant="outline" @click="refresh">{{ t('刷新仓库列表') }}</Button>
      </div>
    </DialogContent>
  </Dialog>
</template>
