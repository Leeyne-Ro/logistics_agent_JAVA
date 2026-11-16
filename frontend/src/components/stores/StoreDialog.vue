<script setup lang="ts">
import { t } from '@/i18n'
import { computed, reactive, ref } from 'vue'
import { createStore, setStoreEnabled, updateStore, type Store } from '@/api/stores'
import RecordDialog from '@/components/common/RecordDialog.vue'
import { Field, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Textarea } from '@/components/ui/textarea'
import { formatServiceDuration } from '@/utils/taskTime'

const props = defineProps<{ store?: Store; disabled: boolean }>()
const emit = defineEmits<{
  saved: [message: string, created: boolean]
  failed: [message: string]
  refresh: []
}>()

const form = reactive({
  name: '',
  address: '',
  longitude: '' as number | string,
  latitude: '' as number | string,
  start: '',
  end: '',
  duration: '' as number | string,
  remark: '',
})
const submitted = ref(false)
const record = computed(
  () =>
    props.store && {
      name: props.store.name,
      code: props.store.displayCode,
      enabled: props.store.enabled,
    },
)
const invalidName = computed(() => submitted.value && !form.name.trim())
const invalidAddress = computed(() => submitted.value && !form.address.trim())

function clockTime(value: string) {
  if (!value) return null
  return value.length === 5 ? value + ':00' : value
}

function clockSeconds(value: string) {
  const [hours, minutes, seconds] = value.split(':').map(Number)
  return hours * 3600 + minutes * 60 + seconds
}

const windowError = computed(() => {
  if (!submitted.value) return ''
  const start = clockTime(form.start)
  const end = clockTime(form.end)
  if (!start && !end) return ''
  if (!start || !end) return t('请同时填写默认收货开始和结束时间。')
  return end <= start ? t('收货结束时间必须晚于开始时间。') : ''
})

const durationError = computed(() => {
  if (!submitted.value || windowError.value || form.duration === '') return ''
  const start = clockTime(form.start)
  const end = clockTime(form.end)
  return start && end && Number(form.duration) > clockSeconds(end) - clockSeconds(start)
    ? t('服务时长不能超过收货时段。')
    : ''
})

function resetForm() {
  const store = props.store
  Object.assign(form, {
    name: store?.name ?? '',
    address: store?.address ?? '',
    longitude: store?.longitude ?? '',
    latitude: store?.latitude ?? '',
    start: store?.defaultReceiveStart ?? '',
    end: store?.defaultReceiveEnd ?? '',
    duration: store?.defaultServiceDurationSeconds ?? '',
    remark: store?.remark ?? '',
  })
  submitted.value = false
}

async function save() {
  submitted.value = true
  if (invalidName.value || invalidAddress.value || windowError.value || durationError.value)
    return false

  const values = {
    name: form.name.trim(),
    address: form.address.trim(),
    longitude: Number(form.longitude),
    latitude: Number(form.latitude),
    defaultReceiveStart: clockTime(form.start),
    defaultReceiveEnd: clockTime(form.end),
    defaultServiceDurationSeconds: form.duration === '' ? null : Number(form.duration),
    remark: form.remark || null,
  }

  if (props.store) await updateStore(props.store, values)
  else await createStore(values)
  return true
}

async function changeStatus(enabled: boolean) {
  if (props.store) await setStoreEnabled(props.store, enabled)
}
</script>

<template>
  <RecordDialog
    :label="t('门店')"
    :description="t('填写门店资料和默认收货信息。')"
    :disable-hint="t('门店仍有待备齐或已备齐的任务时，系统会阻止停用。')"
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
        <FieldLabel for="store-name">{{ t('门店名称') }}</FieldLabel>
        <Input
          id="store-name"
          v-model="form.name"
          maxlength="100"
          required
          :disabled="busy"
          :aria-invalid="invalidName || undefined"
          :aria-describedby="invalidName ? 'store-name-error' : undefined"
        />
        <FieldError v-if="invalidName" id="store-name-error" class="text-xs">{{
          t('请输入门店名称。')
        }}</FieldError>
      </Field>
      <Field>
        <FieldLabel for="store-address">{{ t('门店地址') }}</FieldLabel>
        <Input
          id="store-address"
          v-model="form.address"
          maxlength="255"
          required
          :disabled="busy"
          :aria-invalid="invalidAddress || undefined"
          :aria-describedby="invalidAddress ? 'store-address-error' : undefined"
        />
        <FieldError v-if="invalidAddress" id="store-address-error" class="text-xs">{{
          t('请输入门店地址。')
        }}</FieldError>
      </Field>
      <div class="grid gap-4 sm:grid-cols-2">
        <Field>
          <FieldLabel for="store-longitude">{{ t('经度（GCJ-02）') }}</FieldLabel>
          <Input
            id="store-longitude"
            v-model="form.longitude"
            type="number"
            min="-180"
            max="180"
            step="0.0000001"
            required
            :disabled="busy"
          />
        </Field>
        <Field>
          <FieldLabel for="store-latitude">{{ t('纬度（GCJ-02）') }}</FieldLabel>
          <Input
            id="store-latitude"
            v-model="form.latitude"
            type="number"
            min="-90"
            max="90"
            step="0.0000001"
            required
            :disabled="busy"
          />
        </Field>
        <Field>
          <FieldLabel for="store-start">{{ t('默认收货开始（北京时间）') }}</FieldLabel>
          <Input
            id="store-start"
            v-model="form.start"
            type="time"
            step="1"
            :disabled="busy"
            :aria-invalid="(!!windowError && !form.start) || undefined"
            :aria-describedby="windowError ? 'store-window-error' : undefined"
          />
        </Field>
        <Field>
          <FieldLabel for="store-end">{{ t('默认收货结束（北京时间）') }}</FieldLabel>
          <Input
            id="store-end"
            v-model="form.end"
            type="time"
            step="1"
            :disabled="busy"
            :aria-invalid="!!windowError || undefined"
            :aria-describedby="windowError ? 'store-window-error' : undefined"
          />
          <FieldError v-if="windowError" id="store-window-error" class="text-xs">{{
            windowError
          }}</FieldError>
        </Field>
      </div>
      <Field>
        <FieldLabel for="store-duration">{{ t('默认服务时长（秒，选填）') }}</FieldLabel>
        <Input
          id="store-duration"
          v-model="form.duration"
          type="number"
          min="0"
          max="86399"
          step="1"
          :disabled="busy"
          :aria-invalid="!!durationError || undefined"
          :aria-describedby="durationError ? 'store-duration-error' : undefined"
        />
        <FieldError v-if="durationError" id="store-duration-error" class="text-xs">{{
          durationError
        }}</FieldError>
      </Field>
      <Field>
        <FieldLabel for="store-remark">{{ t('备注（选填）') }}</FieldLabel>
        <Textarea id="store-remark" v-model="form.remark" maxlength="200" :disabled="busy" />
      </Field>
    </template>

    <template v-if="store" #details>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('门店名称') }}</dt>
        <dd class="wrap-break-word">{{ store.name }}</dd>
      </div>
      <div class="sm:col-span-2">
        <dt class="text-gray-500 dark:text-gray-400">{{ t('门店地址') }}</dt>
        <dd class="wrap-break-word">{{ store.address }}</dd>
      </div>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('经度（GCJ-02）') }}</dt>
        <dd>{{ store.longitude }}</dd>
      </div>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('纬度（GCJ-02）') }}</dt>
        <dd>{{ store.latitude }}</dd>
      </div>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('默认收货时段') }}</dt>
        <dd>
          {{
            store.defaultReceiveStart && store.defaultReceiveEnd
              ? `${store.defaultReceiveStart}–${store.defaultReceiveEnd}`
              : '—'
          }}
        </dd>
      </div>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('默认服务时长') }}</dt>
        <dd>
          {{
            store.defaultServiceDurationSeconds !== null
              ? formatServiceDuration(store.defaultServiceDurationSeconds)
              : '—'
          }}
        </dd>
      </div>
      <div class="sm:col-span-2">
        <dt class="text-gray-500 dark:text-gray-400">{{ t('备注') }}</dt>
        <dd class="wrap-break-word whitespace-pre-wrap">{{ store.remark || '—' }}</dd>
      </div>
    </template>
  </RecordDialog>
</template>
