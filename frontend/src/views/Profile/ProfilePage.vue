<script setup lang="ts">
import { t } from '@/i18n'
import { onMounted, onUnmounted, reactive, ref } from 'vue'
import { ApiError, errorMessage } from '@/api/client'
import {
  currentUser,
  refreshCurrentUser,
  roleLabels,
  updateOwnProfile,
  type User,
} from '@/api/session'
import ComponentCard from '@/components/common/ComponentCard.vue'
import OperationNotice, {
  type OperationNoticeMessage,
} from '@/components/common/OperationNotice.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Field, FieldDescription, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'

const profileFields = [
  { key: 'username', label: '用户名', type: 'text', maxlength: 64 },
  { key: 'name', label: '姓名', type: 'text', maxlength: 24 },
  { key: 'phone', label: '手机号', type: 'tel', maxlength: 11 },
] as const
const draft = reactive({ username: '', name: '', phone: '' })
const loading = ref(true)
const loadError = ref('')
const conflict = ref(false)
const savingProfile = ref(false)
const notice = ref<OperationNoticeMessage | null>(null)
const controller = new AbortController()

const profile = currentUser

function fillDraft(account: User) {
  draft.username = account.username
  draft.name = account.name
  draft.phone = account.phone
}

async function loadProfile() {
  loading.value = true
  loadError.value = ''
  try {
    const account = await refreshCurrentUser(controller.signal)
    fillDraft(account)
    conflict.value = false
  } catch (error) {
    if (!controller.signal.aborted) loadError.value = errorMessage(error, t('无法加载个人信息。'))
  } finally {
    loading.value = false
  }
}

async function saveProfile() {
  if (!profile.value || savingProfile.value || loading.value || conflict.value) return
  const values = {
    username: draft.username.trim(),
    name: draft.name.trim(),
    phone: draft.phone.trim(),
  }
  if (!values.username || !values.name || !values.phone) {
    notice.value = { message: t('请填写用户名、姓名和手机号。'), variant: 'destructive' }
    return
  }

  savingProfile.value = true
  try {
    const account = await updateOwnProfile({ ...values, version: profile.value.version })
    fillDraft(account)
    notice.value = { message: t('个人信息已保存。'), variant: 'success' }
  } catch (error) {
    conflict.value = error instanceof ApiError && error.code === 'DATA_VERSION_CONFLICT'
    notice.value = { message: errorMessage(error, t('保存个人信息失败。')), variant: 'destructive' }
  } finally {
    savingProfile.value = false
  }
}

onMounted(loadProfile)
onUnmounted(() => controller.abort())
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('个人信息')" />
    <OperationNotice v-model="notice" />

    <div class="max-w-3xl">
      <ComponentCard :title="t('基础资料')">
        <p v-if="loading" role="status" class="text-sm text-gray-500 dark:text-gray-400">
          {{ t('正在加载个人信息…') }}
        </p>
        <Alert v-else-if="loadError" variant="destructive">
          <AlertDescription>{{ loadError }}</AlertDescription>
          <Button class="mt-2 w-fit" size="sm" variant="outline" @click="loadProfile">{{
            t('重新加载')
          }}</Button>
        </Alert>
        <template v-else-if="profile">
          <dl class="grid gap-3 text-sm sm:grid-cols-2">
            <div class="sm:col-span-2">
              <dt class="text-gray-500 dark:text-gray-400">{{ t('用户编号') }}</dt>
              <dd class="wrap-break-word text-gray-800 dark:text-gray-100">
                {{ profile.displayCode }}
              </dd>
            </div>
            <div>
              <dt class="text-gray-500 dark:text-gray-400">{{ t('角色') }}</dt>
              <dd class="text-gray-800 dark:text-gray-100">{{ t(roleLabels[profile.role]) }}</dd>
            </div>
            <div>
              <dt class="text-gray-500 dark:text-gray-400">{{ t('所属仓库') }}</dt>
              <dd class="text-gray-800 dark:text-gray-100">{{ profile.warehouseName || '—' }}</dd>
            </div>
          </dl>
          <form class="space-y-4" @submit.prevent="saveProfile">
            <Field v-for="field in profileFields" :key="field.key">
              <FieldLabel :for="`profile-${field.key}`">{{ t(field.label) }}</FieldLabel>
              <Input
                :id="`profile-${field.key}`"
                v-model="draft[field.key]"
                :type="field.type"
                :maxlength="field.maxlength"
                required
                :disabled="savingProfile || conflict"
              />
              <FieldDescription v-if="field.key === 'username'">{{
                t('修改用户名后需要重新登录。')
              }}</FieldDescription>
            </Field>
            <Button v-if="conflict" variant="outline" @click="loadProfile">{{
              t('重新加载资料')
            }}</Button>
            <Button v-else type="submit" :disabled="savingProfile">{{
              savingProfile ? t('保存中…') : t('保存资料')
            }}</Button>
          </form>
        </template>
      </ComponentCard>
    </div>
  </AdminLayout>
</template>
