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

const open = ref(false)
const busy = ref(false)
const mode = ref<'details' | 'form' | 'status'>('details')
const versionConflict = ref(false)
const submitted = ref(false)
const draft = reactive({
  name: '',
  address: '',
  longitude: '' as string | number,
  latitude: '' as string | number,
  remark: '',
})

const invalidName = computed(() => submitted.value && !draft.name.trim())
const invalidAddress = computed(() => submitted.value && !draft.address.trim())
const statusAction = computed(() => (props.warehouse?.enabled ? t('停用') : t('启用')))
const title = computed(() => {
  if (mode.value === 'status') return t`${statusAction.value}仓库`
  if (mode.value === 'form') return props.warehouse ? t('编辑仓库') : t('新增仓库')
  return t('仓库详情')
})

function openForm() {
  const warehouse = props.warehouse
  draft.name = warehouse?.name ?? ''
  draft.address = warehouse?.address ?? ''
  draft.longitude = warehouse?.longitude ?? ''
  draft.latitude = warehouse?.latitude ?? ''
  draft.remark = warehouse?.remark ?? ''
  submitted.value = false
  mode.value = 'form'
}

function setOpen(value: boolean) {
  if (busy.value) return
  if (value) {
    versionConflict.value = false
    if (props.warehouse) mode.value = 'details'
    else openForm()
  }
  open.value = value
}

async function perform(
  action: () => Promise<Warehouse>,
  message: string,
  fallback: string,
  created = false,
) {
  if (busy.value || versionConflict.value) return
  busy.value = true

  try {
    await action()
    open.value = false
    emit('saved', message, created)
  } catch (error) {
    versionConflict.value = error instanceof ApiError && error.code === 'DATA_VERSION_CONFLICT'
    emit('failed', errorMessage(error, fallback))
  } finally {
    busy.value = false
  }
}

function save() {
  submitted.value = true
  if (invalidName.value || invalidAddress.value) return

  const values: WarehouseValues = {
    name: draft.name.trim(),
    address: draft.address.trim(),
    longitude: Number(draft.longitude),
    latitude: Number(draft.latitude),
    remark: draft.remark || null,
  }

  const warehouse = props.warehouse
  if (!warehouse) {
    return perform(
      () => createWarehouse(values),
      t('仓库已新增，当前为停用状态。'),
      t('新增仓库失败。'),
      true,
    )
  }
  return perform(
    () => updateWarehouse(warehouse.id, warehouse.version, values),
    t('仓库资料已保存。'),
    t('保存仓库失败。'),
  )
}

function confirmStatus() {
  const warehouse = props.warehouse
  if (!warehouse) return
  const actionLabel = statusAction.value
  return perform(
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
  open.value = false
  emit('refresh')
}
</script>

<template>
  <Dialog :open="open" @update:open="setOpen">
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
            v-model="draft.name"
            required
            maxlength="100"
            :disabled="busy"
            :aria-invalid="invalidName || undefined"
            :aria-describedby="invalidName ? 'warehouse-name-error' : undefined"
          />
          <FieldError v-if="invalidName" id="warehouse-name-error" class="text-xs">{{
            t('请输入仓库名称。')
          }}</FieldError>
        </Field>
        <Field>
          <FieldLabel for="warehouse-address">{{ t('仓库地址') }}</FieldLabel>
          <Input
            id="warehouse-address"
            v-model="draft.address"
            required
            maxlength="255"
            :disabled="busy"
            :aria-invalid="invalidAddress || undefined"
            :aria-describedby="invalidAddress ? 'warehouse-address-error' : undefined"
          />
          <FieldError v-if="invalidAddress" id="warehouse-address-error" class="text-xs">{{
            t('请输入仓库地址。')
          }}</FieldError>
        </Field>
        <div class="grid gap-4 sm:grid-cols-2">
          <Field>
            <FieldLabel for="warehouse-longitude">{{ t('经度（GCJ-02）') }}</FieldLabel>
            <Input
              id="warehouse-longitude"
              v-model="draft.longitude"
              type="number"
              min="-180"
              max="180"
              step="0.0000001"
              required
              :disabled="busy"
            />
          </Field>
          <Field>
            <FieldLabel for="warehouse-latitude">{{ t('纬度（GCJ-02）') }}</FieldLabel>
            <Input
              id="warehouse-latitude"
              v-model="draft.latitude"
              type="number"
              min="-90"
              max="90"
              step="0.0000001"
              required
              :disabled="busy"
            />
          </Field>
        </div>
        <Field>
          <FieldLabel for="warehouse-remark">{{ t('备注（选填）') }}</FieldLabel>
          <Textarea id="warehouse-remark" v-model="draft.remark" maxlength="500" :disabled="busy" />
        </Field>
        <DialogFooter v-if="!versionConflict">
          <Button variant="outline" :disabled="busy" @click="goBack">{{ t('返回') }}</Button>
          <Button type="submit" :disabled="busy">{{ busy ? t('保存中…') : t('保存仓库') }}</Button>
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
        <DialogFooter v-if="!versionConflict">
          <Button variant="outline" :disabled="busy" @click="goBack">{{ t('返回') }}</Button>
          <Button
            type="submit"
            :variant="warehouse.enabled ? 'destructive' : 'default'"
            :disabled="busy"
          >
            {{ busy ? t('提交中…') : t`确认${statusAction}` }}
          </Button>
        </DialogFooter>
      </form>

      <div v-if="versionConflict" class="space-y-2">
        <FeedbackNotice :message="t('仓库资料已更新，请刷新列表后再操作。')" />
        <Button variant="outline" @click="refresh">{{ t('刷新仓库列表') }}</Button>
      </div>
    </DialogContent>
  </Dialog>
</template>
