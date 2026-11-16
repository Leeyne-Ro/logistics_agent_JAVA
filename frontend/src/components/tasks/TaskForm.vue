<script setup lang="ts">
import { t } from '@/i18n'
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { errorMessage } from '@/api/client'
import { currentUser } from '@/api/session'
import {
  listTaskStores,
  type DeliveryTask,
  type StoreOption,
  type TaskCreateValues,
  type WarehouseOption,
} from '@/api/tasks'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { DialogFooter } from '@/components/ui/dialog'
import { Field, FieldDescription, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import { Textarea } from '@/components/ui/textarea'
import { formatReceiveTime } from '@/utils/taskTime'

const props = defineProps<{
  task?: DeliveryTask
  warehouses?: WarehouseOption[]
  initialWarehouseId?: string
  initialBusinessDate?: string
  busy: boolean
  blocked?: boolean
}>()

const emit = defineEmits<{
  submit: [values: TaskCreateValues]
  close: []
}>()

const showWarehousePicker = computed(
  () => !props.task && currentUser.value?.role === 'system_admin',
)
const form = reactive({
  warehouseId: props.initialWarehouseId ?? '',
  storeId: props.task ? String(props.task.storeId) : '',
  businessDate: props.task?.businessDate ?? props.initialBusinessDate ?? '',
  weightKg: props.task?.weightKg ?? '',
  volumeM3: props.task?.volumeM3 ?? '',
  receiveWindowStart: props.task ? formatReceiveTime(props.task.receiveWindowStart) : '',
  receiveWindowEnd: props.task ? formatReceiveTime(props.task.receiveWindowEnd) : '',
  serviceDurationSeconds: props.task?.serviceDurationSeconds ?? '',
  remark: props.task?.remark ?? '',
  externalTaskNo: '',
})

const stores = ref<StoreOption[]>([])
const loadingStores = ref(true)
const storesError = ref('')
const validationError = ref('')
const showReceiveWindowError = ref(false)
const controller = new AbortController()

const currentStoreMissing = computed(
  () => props.task && !stores.value.some((store) => store.id === props.task?.storeId),
)

function clockTime(value: string) {
  return value.length === 5 ? `${value}:00` : value
}

function secondsSinceMidnight(value: string) {
  const [hours, minutes, seconds] = value.split(':').map(Number)
  return hours * 3600 + minutes * 60 + seconds
}

const receiveWindowSeconds = computed(
  () =>
    secondsSinceMidnight(clockTime(form.receiveWindowEnd)) -
    secondsSinceMidnight(clockTime(form.receiveWindowStart)),
)
const invalidReceiveWindow = computed(
  () => showReceiveWindowError.value && receiveWindowSeconds.value <= 0,
)

watch(
  () => form.storeId,
  (id) => {
    if (props.task) return
    const store = stores.value.find((item) => String(item.id) === id)
    form.receiveWindowStart = store?.defaultReceiveStart ?? ''
    form.receiveWindowEnd = store?.defaultReceiveEnd ?? ''
    form.serviceDurationSeconds = store?.defaultServiceDurationSeconds ?? ''
  },
)

async function loadStores() {
  loadingStores.value = true
  storesError.value = ''
  try {
    stores.value = await listTaskStores(controller.signal)
  } catch (error) {
    if (!controller.signal.aborted) {
      storesError.value = errorMessage(error, t('无法加载启用门店。'))
    }
  } finally {
    loadingStores.value = false
  }
}

function submit() {
  if (props.busy || props.blocked || loadingStores.value || storesError.value) return
  validationError.value = ''

  if (!form.storeId || (showWarehousePicker.value && !form.warehouseId)) {
    validationError.value = t('请选择发出仓库和收货门店。')
    return
  }

  const start = clockTime(form.receiveWindowStart)
  const end = clockTime(form.receiveWindowEnd)
  const windowSeconds = receiveWindowSeconds.value
  const serviceSeconds = Number(form.serviceDurationSeconds)
  if (windowSeconds <= 0) {
    showReceiveWindowError.value = true
    return
  }
  if (serviceSeconds > windowSeconds) {
    validationError.value = t('服务时长不能超过收货时段。')
    return
  }

  emit('submit', {
    storeId: Number(form.storeId),
    businessDate: form.businessDate,
    weightKg: Number(form.weightKg),
    volumeM3: Number(form.volumeM3),
    receiveWindowStart: start,
    receiveWindowEnd: end,
    serviceDurationSeconds: serviceSeconds,
    remark: form.remark === '' ? null : form.remark,
    ...(showWarehousePicker.value ? { warehouseId: Number(form.warehouseId) } : {}),
    ...(!props.task && form.externalTaskNo.trim()
      ? { externalTaskNo: form.externalTaskNo.trim() }
      : {}),
  })
}

onMounted(loadStores)
onUnmounted(() => controller.abort())
</script>

<template>
  <form class="space-y-5" @submit.prevent="submit">
    <Alert v-if="storesError" variant="destructive">
      <AlertDescription>{{ storesError }}</AlertDescription>
      <Button class="mt-2 w-fit" size="sm" variant="outline" @click="loadStores">{{
        t('重试')
      }}</Button>
    </Alert>
    <Alert v-else-if="!loadingStores && !stores.length && !task" variant="warning">
      <AlertDescription>{{ t('当前没有启用门店。请启用门店后再新增任务。') }}</AlertDescription>
    </Alert>
    <Alert v-if="showWarehousePicker && !warehouses?.length" variant="warning">
      <AlertDescription>{{ t('当前没有启用仓库。请启用仓库后再新增任务。') }}</AlertDescription>
    </Alert>

    <div class="grid gap-4 sm:grid-cols-2">
      <Field v-if="showWarehousePicker">
        <FieldLabel for="task-form-warehouse">{{ t('发出仓库') }}</FieldLabel>
        <Select v-model="form.warehouseId" :disabled="busy || !warehouses?.length">
          <SelectTrigger id="task-form-warehouse">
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
      </Field>
      <Field v-else>
        <FieldLabel>{{ t('发出仓库') }}</FieldLabel>
        <p>{{ task ? task.warehouseName || '—' : currentUser?.warehouseName || t('所属仓库') }}</p>
      </Field>

      <Field>
        <FieldLabel for="task-form-store">{{ t('收货门店') }}</FieldLabel>
        <Select
          v-model="form.storeId"
          :disabled="busy || loadingStores || !!storesError || !stores.length"
        >
          <SelectTrigger id="task-form-store">
            <SelectValue :placeholder="loadingStores ? t('正在加载门店…') : t('请选择收货门店')" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem v-if="task && currentStoreMissing" :value="String(task.storeId)">
              {{ task.storeNameSnapshot }} {{ t('· 原任务门店') }}
            </SelectItem>
            <SelectItem v-for="store in stores" :key="store.id" :value="String(store.id)">
              {{ store.name }} · {{ store.displayCode }}
            </SelectItem>
          </SelectContent>
        </Select>
      </Field>

      <Field>
        <FieldLabel for="task-form-date">{{ t('配送日期') }}</FieldLabel>
        <Input
          id="task-form-date"
          v-model="form.businessDate"
          type="date"
          required
          :disabled="busy"
        />
      </Field>

      <Field v-if="!task">
        <FieldLabel for="task-form-external">{{ t('外部任务编号（选填）') }}</FieldLabel>
        <Input
          id="task-form-external"
          v-model="form.externalTaskNo"
          maxlength="64"
          :disabled="busy"
        />
      </Field>

      <Field>
        <FieldLabel for="task-form-weight">{{ t('重量（kg）') }}</FieldLabel>
        <Input
          id="task-form-weight"
          v-model="form.weightKg"
          type="number"
          min="0.001"
          max="9999999.999"
          step="0.001"
          required
          :disabled="busy"
        />
      </Field>
      <Field>
        <FieldLabel for="task-form-volume">{{ t('体积（m³）') }}</FieldLabel>
        <Input
          id="task-form-volume"
          v-model="form.volumeM3"
          type="number"
          min="0.000001"
          max="9999.999999"
          step="0.000001"
          required
          :disabled="busy"
        />
      </Field>

      <Field>
        <FieldLabel for="task-form-start">{{ t('收货开始（北京时间）') }}</FieldLabel>
        <Input
          id="task-form-start"
          v-model="form.receiveWindowStart"
          type="time"
          step="1"
          required
          :disabled="busy"
        />
      </Field>
      <Field>
        <FieldLabel for="task-form-end">{{ t('收货结束（北京时间）') }}</FieldLabel>
        <Input
          id="task-form-end"
          v-model="form.receiveWindowEnd"
          type="time"
          step="1"
          required
          :disabled="busy"
          :aria-invalid="invalidReceiveWindow || undefined"
          :aria-describedby="invalidReceiveWindow ? 'task-form-end-error' : undefined"
        />
        <FieldError v-if="invalidReceiveWindow" id="task-form-end-error" class="text-xs">
          {{ t('收货结束时间必须晚于开始时间。') }}
        </FieldError>
      </Field>
      <Field>
        <FieldLabel for="task-form-duration">{{ t('服务时长（秒）') }}</FieldLabel>
        <Input
          id="task-form-duration"
          v-model="form.serviceDurationSeconds"
          type="number"
          min="0"
          max="86399"
          step="1"
          required
          :disabled="busy"
        />
      </Field>
    </div>

    <Field>
      <FieldLabel for="task-form-remark">{{ t('备注（选填）') }}</FieldLabel>
      <Textarea id="task-form-remark" v-model="form.remark" maxlength="200" :disabled="busy" />
      <FieldDescription v-if="task?.status === 'ready'">
        {{ t('修改配送内容后，任务将回到待备齐。') }}
      </FieldDescription>
    </Field>

    <FieldError v-if="validationError" class="text-xs">{{ validationError }}</FieldError>

    <DialogFooter>
      <Button variant="outline" :disabled="busy" @click="emit('close')">{{ t('返回') }}</Button>
      <Button
        type="submit"
        :disabled="
          busy ||
          blocked ||
          loadingStores ||
          !!storesError ||
          (!task && !stores.length) ||
          (showWarehousePicker && !warehouses?.length)
        "
      >
        {{ busy ? t('保存中…') : t('保存任务') }}
      </Button>
    </DialogFooter>
  </form>
</template>
