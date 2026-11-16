<script setup lang="ts">
import { ref } from 'vue'
import { errorMessage } from '@/api/client'
import { changeOwnPassword } from '@/api/session'
import ComponentCard from '@/components/common/ComponentCard.vue'
import OperationNotice, {
  type OperationNoticeMessage,
} from '@/components/common/OperationNotice.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import { Button } from '@/components/ui/button'
import { Field, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { useFormValidation } from '@/composables/useFormValidation'
import { t } from '@/i18n'

const notice = ref<OperationNoticeMessage | null>(null)
const passwordFields = [
  { key: 'oldPassword', label: '当前密码', autocomplete: 'current-password' },
  { key: 'newPassword', label: '新密码', autocomplete: 'new-password' },
  { key: 'confirmPassword', label: '确认新密码', autocomplete: 'new-password' },
] as const
const {
  values: password,
  errorOf,
  touch,
  reset: resetPassword,
  handleSubmit,
  isSubmitting: savingPassword,
} = useFormValidation({ oldPassword: '', newPassword: '', confirmPassword: '' }, (values) => {
  const errors: Partial<Record<keyof typeof values, string>> = {}
  if (!values.oldPassword.trim()) errors.oldPassword = t('请输入当前密码。')
  if (
    !values.newPassword.trim() ||
    values.newPassword.length < 6 ||
    values.newPassword.length > 64
  ) {
    errors.newPassword = t('新密码须为 6 至 64 个字符。')
  } else if (new TextEncoder().encode(values.newPassword).length > 72) {
    errors.newPassword = t('新密码不能超过 72 字节。')
  } else if (values.newPassword === values.oldPassword) {
    errors.newPassword = t('新密码必须与当前密码不同。')
  }
  if (!values.confirmPassword.trim() || values.newPassword !== values.confirmPassword) {
    errors.confirmPassword = t('请再次输入相同的新密码。')
  }
  return errors
})

const savePassword = handleSubmit(async (values) => {
  try {
    await changeOwnPassword(values)
    resetPassword()
  } catch (error) {
    notice.value = { message: errorMessage(error, t('修改密码失败。')), variant: 'destructive' }
  }
})
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('修改密码')" />
    <OperationNotice v-model="notice" />

    <div class="max-w-xl">
      <ComponentCard :title="t('修改密码')" :desc="t('修改成功后，请使用新密码重新登录。')">
        <form class="space-y-4" novalidate @submit="savePassword">
          <Field v-for="field in passwordFields" :key="field.key">
            <FieldLabel :for="`profile-${field.key}`">{{ t(field.label) }}</FieldLabel>
            <Input
              :id="`profile-${field.key}`"
              v-model="password[field.key]"
              type="password"
              :autocomplete="field.autocomplete"
              required
              :disabled="savingPassword"
              :aria-invalid="!!errorOf(field.key) || undefined"
              :aria-describedby="errorOf(field.key) ? `profile-${field.key}-error` : undefined"
              @blur="touch(field.key)"
            />
            <FieldError
              v-if="errorOf(field.key)"
              :id="`profile-${field.key}-error`"
              class="text-xs"
              >{{ errorOf(field.key) }}</FieldError
            >
          </Field>
          <Button type="submit" :disabled="savingPassword">{{
            savingPassword ? t('提交中…') : t('修改密码')
          }}</Button>
        </form>
      </ComponentCard>
    </div>
  </AdminLayout>
</template>
