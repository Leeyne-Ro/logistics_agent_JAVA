<script setup lang="ts">
import { t } from '@/i18n'
import FeedbackNotice from '@/components/common/FeedbackNotice.vue'
import { computed, ref } from 'vue'
import { ApiError, errorMessage } from '@/api/client'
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

const props = defineProps<{
  label: string
  record?: { name: string; code: string; enabled: boolean }
  description?: string
  disableHint?: string
  disableStatusChange?: boolean
  extraAction?: {
    label: string
    confirmation: string
    success: string
    run: () => Promise<unknown>
  }
  disabled: boolean
  save: () => Promise<boolean>
  changeStatus: (enabled: boolean) => Promise<unknown>
}>()

const emit = defineEmits<{
  edit: []
  saved: [message: string, created: boolean]
  failed: [message: string]
  refresh: []
}>()

const recordDialogOpen = ref(false)
const submittingRecord = ref(false)
const mode = ref<'details' | 'form' | 'status' | 'extra'>('details')
const hasVersionConflict = ref(false)
const statusActionLabel = computed(() => (props.record?.enabled ? t('停用') : t('启用')))
const title = computed(() => {
  if (mode.value === 'extra') return props.extraAction?.label ?? props.label
  if (mode.value === 'status') return t`${statusActionLabel.value}${props.label}`
  if (mode.value === 'form') return props.record ? t`编辑${props.label}` : t`新增${props.label}`
  return t`${props.label}详情`
})

function showForm() {
  emit('edit')
  mode.value = 'form'
}

function setOpen(next: boolean) {
  if (submittingRecord.value) return
  if (next) {
    hasVersionConflict.value = false
    if (props.record) mode.value = 'details'
    else showForm()
  }
  recordDialogOpen.value = next
}

async function submit() {
  if (submittingRecord.value || hasVersionConflict.value) return
  const changingStatus = mode.value === 'status'
  const extra = mode.value === 'extra' ? props.extraAction : undefined
  const created = !props.record
  const action = changingStatus ? statusActionLabel.value : created ? t('新增') : t('保存')
  submittingRecord.value = true

  try {
    if (extra) await extra.run()
    else if (changingStatus) await props.changeStatus(!props.record?.enabled)
    else if (!(await props.save())) return

    recordDialogOpen.value = false
    emit('saved', extra?.success ?? t`${props.label}已${action}。`, created)
  } catch (error) {
    hasVersionConflict.value = error instanceof ApiError && error.code === 'DATA_VERSION_CONFLICT'
    emit(
      'failed',
      errorMessage(error, extra ? t`${extra.label}失败。` : t`${action}${props.label}失败。`),
    )
  } finally {
    submittingRecord.value = false
  }
}

function goBack() {
  if (props.record) mode.value = 'details'
  else setOpen(false)
}

function refresh() {
  recordDialogOpen.value = false
  emit('refresh')
}
</script>

<template>
  <Dialog :open="recordDialogOpen" @update:open="setOpen">
    <DialogTrigger as-child>
      <Button
        v-if="record"
        variant="outline"
        size="sm"
        :disabled="disabled"
        :aria-label="t`查看${label} ${record.name} 的详情`"
        >{{ t('详情') }}</Button
      >
      <Button v-else :disabled="disabled">{{ t`新增${label}` }}</Button>
    </DialogTrigger>

    <DialogContent class="max-h-[calc(100dvh-2rem)] overflow-y-auto sm:max-w-xl">
      <DialogHeader class="pe-8">
        <DialogTitle>{{ title }}</DialogTitle>
        <DialogDescription :class="!record?.code && !description ? 'sr-only' : undefined">{{
          record?.code || description || label
        }}</DialogDescription>
      </DialogHeader>

      <form v-if="mode === 'form'" class="space-y-4" @submit.prevent="submit">
        <slot name="fields" :busy="submittingRecord" />
        <DialogFooter v-if="!hasVersionConflict">
          <Button variant="outline" :disabled="submittingRecord" @click="goBack">{{
            t('返回')
          }}</Button>
          <Button type="submit" :disabled="submittingRecord">{{
            submittingRecord ? t('保存中…') : t('保存')
          }}</Button>
        </DialogFooter>
      </form>

      <template v-else-if="record && mode === 'details'">
        <dl class="grid gap-4 sm:grid-cols-2">
          <div>
            <dt class="text-gray-500 dark:text-gray-400">{{ t('状态') }}</dt>
            <dd>
              <Badge :color="record.enabled ? 'success' : 'gray'" size="sm">
                {{ record.enabled ? t('已启用') : t('已停用') }}
              </Badge>
            </dd>
          </div>
          <slot name="details" />
        </dl>
        <DialogFooter>
          <Button v-if="!disableStatusChange" variant="outline" @click="mode = 'status'">
            {{ t`${statusActionLabel}${label}` }}
          </Button>
          <Button v-if="extraAction" variant="outline" @click="mode = 'extra'">
            {{ extraAction.label }}
          </Button>
          <Button @click="showForm">{{ t('编辑资料') }}</Button>
        </DialogFooter>
      </template>

      <form v-else-if="record" class="space-y-4" @submit.prevent="submit">
        <p v-if="mode === 'extra'" class="wrap-break-word">{{ extraAction?.confirmation }}</p>
        <p v-else class="wrap-break-word">{{ t`确认${statusActionLabel}「${record.name}」？` }}</p>
        <p
          v-if="mode === 'status' && record.enabled && disableHint"
          class="text-gray-500 dark:text-gray-400"
        >
          {{ disableHint }}
        </p>
        <DialogFooter v-if="!hasVersionConflict">
          <Button variant="outline" :disabled="submittingRecord" @click="goBack">{{
            t('返回')
          }}</Button>
          <Button
            type="submit"
            :variant="mode === 'extra' || record.enabled ? 'destructive' : 'default'"
            :disabled="submittingRecord"
          >
            {{
              submittingRecord
                ? t('提交中…')
                : t`确认${mode === 'extra' ? extraAction?.label : statusActionLabel}`
            }}
          </Button>
        </DialogFooter>
      </form>

      <div v-if="hasVersionConflict" class="space-y-2">
        <FeedbackNotice :message="t`${label}资料已更新，请刷新列表后再操作。`" />
        <Button variant="outline" @click="refresh">{{ t('刷新列表') }}</Button>
      </div>
    </DialogContent>
  </Dialog>
</template>
