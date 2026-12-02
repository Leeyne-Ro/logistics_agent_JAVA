<script setup lang="ts">
import { t } from '@/i18n'
import { computed, reactive, ref } from 'vue'
import { currentUser } from '@/api/session'
import { createVehicle, setVehicleEnabled, updateVehicle, type Vehicle } from '@/api/vehicles'
import type { Warehouse } from '@/api/warehouses'
import RecordDialog from '@/components/common/RecordDialog.vue'
import { Field, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import { Textarea } from '@/components/ui/textarea'

const props = defineProps<{ vehicle?: Vehicle; disabled: boolean; warehouses?: Warehouse[] }>()
const emit = defineEmits<{
  saved: [message: string, created: boolean]
  failed: [message: string]
  refresh: []
}>()

const form = reactive({
  plateNumber: '',
  warehouseId: '',
  weight: '' as string | number,
  volume: '' as string | number,
  remark: '',
})
const hasSubmitted = ref(false)
const record = computed(
  () =>
    props.vehicle && {
      name: props.vehicle.plateNumber,
      code: props.vehicle.displayCode,
      enabled: props.vehicle.enabled,
    },
)
const showWarehousePicker = computed(
  () => !props.vehicle && currentUser.value?.role === 'system_admin',
)
const warehouseName = computed(() =>
  props.vehicle
    ? props.vehicle.warehouseName || '—'
    : currentUser.value?.warehouseName || t('所属仓库'),
)
const isPlateNumberInvalid = computed(() => hasSubmitted.value && !form.plateNumber.trim())
const isWarehouseInvalid = computed(
  () => hasSubmitted.value && showWarehousePicker.value && !form.warehouseId,
)

function resetForm() {
  const vehicle = props.vehicle
  Object.assign(form, {
    plateNumber: vehicle?.plateNumber ?? '',
    warehouseId: '',
    weight: vehicle?.capacityWeightKg ?? '',
    volume: vehicle?.capacityVolumeM3 ?? '',
    remark: vehicle?.remark ?? '',
  })
  hasSubmitted.value = false
}

async function save() {
  hasSubmitted.value = true
  if (isPlateNumberInvalid.value || isWarehouseInvalid.value) return false

  const values = {
    plateNumber: form.plateNumber.trim(),
    capacityWeightKg: Number(form.weight),
    capacityVolumeM3: Number(form.volume),
    remark: form.remark || null,
  }
  if (props.vehicle) await updateVehicle(props.vehicle, values)
  else
    await createVehicle({
      ...values,
      ...(showWarehousePicker.value ? { warehouseId: Number(form.warehouseId) } : {}),
    })
  return true
}

async function changeStatus(enabled: boolean) {
  if (props.vehicle) await setVehicleEnabled(props.vehicle, enabled)
}
</script>

<template>
  <RecordDialog
    :label="t('车辆')"
    :record="record"
    :disabled="disabled"
    :save="save"
    :change-status="changeStatus"
    @edit="resetForm"
    @saved="(message, created) => emit('saved', message, created)"
    @failed="emit('failed', $event)"
    @refresh="emit('refresh')"
  >
    <template #fields="{ busy }">
      <Field>
        <FieldLabel for="vehicle-plate">{{ t('车牌号') }}</FieldLabel>
        <Input
          id="vehicle-plate"
          v-model="form.plateNumber"
          maxlength="10"
          required
          :disabled="busy"
          :aria-invalid="isPlateNumberInvalid || undefined"
          :aria-describedby="isPlateNumberInvalid ? 'vehicle-plate-error' : undefined"
        />
        <FieldError v-if="isPlateNumberInvalid" id="vehicle-plate-error" class="text-xs">{{
          t('请输入车牌号。')
        }}</FieldError>
      </Field>
      <Field v-if="showWarehousePicker">
        <FieldLabel for="vehicle-warehouse">{{ t('所属仓库') }}</FieldLabel>
        <Select v-model="form.warehouseId" :disabled="busy">
          <SelectTrigger
            id="vehicle-warehouse"
            :aria-invalid="isWarehouseInvalid || undefined"
            :aria-describedby="isWarehouseInvalid ? 'vehicle-warehouse-error' : undefined"
          >
            <SelectValue :placeholder="t('请选择所属仓库')" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem
              v-for="warehouse in warehouses"
              :key="warehouse.id"
              :value="String(warehouse.id)"
            >
              {{ warehouse.name }} · {{ warehouse.displayCode
              }}{{ warehouse.enabled ? '' : t('（已停用）') }}
            </SelectItem>
          </SelectContent>
        </Select>
        <FieldError v-if="isWarehouseInvalid" id="vehicle-warehouse-error" class="text-xs">{{
          t('请选择所属仓库。')
        }}</FieldError>
      </Field>
      <div v-else>
        <p class="text-gray-500 dark:text-gray-400">{{ t('所属仓库') }}</p>
        <p>{{ warehouseName }}</p>
      </div>
      <div class="grid gap-4 sm:grid-cols-2">
        <Field>
          <FieldLabel for="vehicle-weight">{{ t('最大载重（kg）') }}</FieldLabel>
          <Input
            id="vehicle-weight"
            v-model="form.weight"
            type="number"
            min="0.001"
            max="9999999.999"
            step="0.001"
            required
            :disabled="busy"
          />
        </Field>
        <Field>
          <FieldLabel for="vehicle-volume">{{ t('最大容积（m³）') }}</FieldLabel>
          <Input
            id="vehicle-volume"
            v-model="form.volume"
            type="number"
            min="0.000001"
            max="9999.999999"
            step="0.000001"
            required
            :disabled="busy"
          />
        </Field>
      </div>
      <Field>
        <FieldLabel for="vehicle-remark">{{ t('备注（选填）') }}</FieldLabel>
        <Textarea id="vehicle-remark" v-model="form.remark" maxlength="200" :disabled="busy" />
      </Field>
    </template>

    <template v-if="vehicle" #details>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('车牌号') }}</dt>
        <dd>{{ vehicle.plateNumber }}</dd>
      </div>
      <div class="sm:col-span-2">
        <dt class="text-gray-500 dark:text-gray-400">{{ t('所属仓库') }}</dt>
        <dd class="wrap-break-word">{{ warehouseName }}</dd>
      </div>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('最大载重') }}</dt>
        <dd>{{ vehicle.capacityWeightKg }} kg</dd>
      </div>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('最大容积') }}</dt>
        <dd>{{ vehicle.capacityVolumeM3 }} m³</dd>
      </div>
      <div class="sm:col-span-2">
        <dt class="text-gray-500 dark:text-gray-400">{{ t('备注') }}</dt>
        <dd class="wrap-break-word whitespace-pre-wrap">{{ vehicle.remark || '—' }}</dd>
      </div>
    </template>
  </RecordDialog>
</template>
