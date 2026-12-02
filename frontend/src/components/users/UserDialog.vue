<script setup lang="ts">
import { t } from '@/i18n'
import { computed, reactive, ref } from 'vue'
import { currentUser, roleLabels, syncCurrentUser, type Role } from '@/api/session'
import {
  createUser,
  resetUserPassword,
  setUserEnabled,
  updateUser,
  type ManagedUser,
} from '@/api/users'
import type { Warehouse } from '@/api/warehouses'
import RecordDialog from '@/components/common/RecordDialog.vue'
import { Field, FieldDescription, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'

const props = defineProps<{
  account?: ManagedUser
  disabled: boolean
  roles: Role[]
  warehouses?: Warehouse[]
}>()
const emit = defineEmits<{
  saved: [message: string, created: boolean]
  failed: [message: string]
  refresh: []
}>()

const form = reactive({
  username: '',
  name: '',
  phone: '',
  role: '' as Role | '',
  warehouseId: '',
})
const hasSubmitted = ref(false)
const record = computed(
  () =>
    props.account && {
      name: props.account.username,
      code: props.account.displayCode,
      enabled: props.account.enabled,
    },
)
const isCurrentUser = computed(() => !!props.account && props.account.id === currentUser.value?.id)
const showWarehousePicker = computed(
  () =>
    !props.account &&
    currentUser.value?.role === 'system_admin' &&
    !!form.role &&
    form.role !== 'system_admin',
)
const warehouseLabel = computed(() => {
  if (props.account) return props.account.warehouseName || '—'
  if (form.role === 'system_admin') return '—'
  return currentUser.value?.warehouseName || '—'
})
const fieldErrors = computed(() => {
  if (!hasSubmitted.value) return {}
  return {
    username: !form.username.trim() ? t('请输入用户名。') : undefined,
    name: !form.name.trim() ? t('请输入姓名。') : undefined,
    phone: !form.phone.trim() ? t('请输入手机号。') : undefined,
    role: !props.account && !form.role ? t('请选择角色。') : undefined,
    warehouse: showWarehousePicker.value && !form.warehouseId ? t('请选择所属仓库。') : undefined,
  }
})
const resetPasswordAction = computed(() => {
  const account = props.account
  if (!account || isCurrentUser.value) return undefined
  return {
    label: '重置密码',
    confirmation: t`确认将「${account.username}」的密码重置为初始密码？该用户需要重新登录。`,
    success: t('密码已重置为初始密码。'),
    run: () => resetUserPassword(account),
  }
})

function resetForm() {
  Object.assign(form, {
    username: props.account?.username ?? '',
    name: props.account?.name ?? '',
    phone: props.account?.phone ?? '',
    role: '',
    warehouseId: '',
  })
  hasSubmitted.value = false
}

async function save() {
  hasSubmitted.value = true
  if (Object.values(fieldErrors.value).some(Boolean)) return false

  const values = {
    username: form.username.trim(),
    name: form.name.trim(),
    phone: form.phone.trim(),
  }
  if (props.account) {
    const saved = await updateUser(props.account, values)
    syncCurrentUser(saved)
  } else if (form.role) {
    await createUser({
      ...values,
      role: form.role,
      ...(showWarehousePicker.value ? { warehouseId: Number(form.warehouseId) } : {}),
    })
  } else {
    return false
  }

  return true
}

async function changeStatus(enabled: boolean) {
  if (props.account && !isCurrentUser.value) await setUserEnabled(props.account, enabled)
}
</script>

<template>
  <RecordDialog
    :label="t('用户')"
    :description="t('填写账号资料。新账号使用系统初始密码。')"
    :record="record"
    :disable-status-change="isCurrentUser"
    :extra-action="resetPasswordAction"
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
        <FieldLabel for="user-username">{{ t('用户名') }}</FieldLabel>
        <Input
          id="user-username"
          v-model="form.username"
          maxlength="64"
          autocomplete="off"
          required
          :disabled="busy"
          :aria-invalid="!!fieldErrors.username || undefined"
          :aria-describedby="
            fieldErrors.username
              ? 'user-username-error'
              : isCurrentUser
                ? 'user-username-hint'
                : undefined
          "
        />
        <FieldError v-if="fieldErrors.username" id="user-username-error" class="text-xs">{{
          fieldErrors.username
        }}</FieldError>
        <FieldDescription v-else-if="isCurrentUser" id="user-username-hint">{{
          t('修改自己的用户名后需要重新登录。')
        }}</FieldDescription>
      </Field>

      <div class="grid gap-4 sm:grid-cols-2">
        <Field>
          <FieldLabel for="user-name">{{ t('姓名') }}</FieldLabel>
          <Input
            id="user-name"
            v-model="form.name"
            maxlength="24"
            required
            :disabled="busy"
            :aria-invalid="!!fieldErrors.name || undefined"
            :aria-describedby="fieldErrors.name ? 'user-name-error' : undefined"
          />
          <FieldError v-if="fieldErrors.name" id="user-name-error" class="text-xs">{{
            fieldErrors.name
          }}</FieldError>
        </Field>
        <Field>
          <FieldLabel for="user-phone">{{ t('手机号') }}</FieldLabel>
          <Input
            id="user-phone"
            v-model="form.phone"
            type="tel"
            maxlength="11"
            required
            :disabled="busy"
            :aria-invalid="!!fieldErrors.phone || undefined"
            :aria-describedby="fieldErrors.phone ? 'user-phone-error' : undefined"
          />
          <FieldError v-if="fieldErrors.phone" id="user-phone-error" class="text-xs">{{
            fieldErrors.phone
          }}</FieldError>
        </Field>
      </div>

      <Field v-if="!account">
        <FieldLabel for="user-role">{{ t('角色') }}</FieldLabel>
        <Select v-model="form.role" :disabled="busy">
          <SelectTrigger
            id="user-role"
            :aria-invalid="!!fieldErrors.role || undefined"
            :aria-describedby="fieldErrors.role ? 'user-role-error' : undefined"
          >
            <SelectValue :placeholder="t('请选择角色')" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem v-for="role in roles" :key="role" :value="role">{{
              t(roleLabels[role])
            }}</SelectItem>
          </SelectContent>
        </Select>
        <FieldError v-if="fieldErrors.role" id="user-role-error" class="text-xs">{{
          fieldErrors.role
        }}</FieldError>
      </Field>
      <div v-else>
        <p class="text-gray-500 dark:text-gray-400">{{ t('角色') }}</p>
        <p>{{ t(roleLabels[account.role]) }}</p>
      </div>

      <Field v-if="showWarehousePicker">
        <FieldLabel for="user-warehouse">{{ t('所属仓库') }}</FieldLabel>
        <Select v-model="form.warehouseId" :disabled="busy || !warehouses?.length">
          <SelectTrigger
            id="user-warehouse"
            :aria-invalid="!!fieldErrors.warehouse || undefined"
            :aria-describedby="fieldErrors.warehouse ? 'user-warehouse-error' : undefined"
          >
            <SelectValue
              :placeholder="warehouses?.length ? t('请选择所属仓库') : t('暂无可选仓库')"
            />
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
        <FieldError v-if="fieldErrors.warehouse" id="user-warehouse-error" class="text-xs">{{
          fieldErrors.warehouse
        }}</FieldError>
      </Field>
      <div v-else-if="account || form.role">
        <p class="text-gray-500 dark:text-gray-400">{{ t('所属仓库') }}</p>
        <p>{{ warehouseLabel }}</p>
      </div>
    </template>

    <template v-if="account" #details>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('用户名') }}</dt>
        <dd class="wrap-break-word">{{ account.username }}</dd>
      </div>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('姓名') }}</dt>
        <dd class="wrap-break-word">{{ account.name }}</dd>
      </div>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('手机号') }}</dt>
        <dd>{{ account.phone }}</dd>
      </div>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('角色') }}</dt>
        <dd>{{ t(roleLabels[account.role]) }}</dd>
      </div>
      <div>
        <dt class="text-gray-500 dark:text-gray-400">{{ t('所属仓库') }}</dt>
        <dd class="wrap-break-word">{{ warehouseLabel }}</dd>
      </div>
    </template>
  </RecordDialog>
</template>
