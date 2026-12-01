<script setup lang="ts">
import { t } from '@/i18n'
import FeedbackNotice from '@/components/common/FeedbackNotice.vue'
import { computed, ref } from 'vue'
import { ApiError, errorMessage } from '@/api/client'
import { cancelTask, deleteTask, markTaskReady, taskStatuses, updateTask } from '@/api/tasks'
import type { DeliveryTask, TaskFormValues } from '@/api/tasks'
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
import { Textarea } from '@/components/ui/textarea'
import { formatTaskDateTime } from '@/utils/taskTime'
import TaskForm from './TaskForm.vue'

const props = defineProps<{ task: DeliveryTask; disabled: boolean }>()
const emit = defineEmits<{ changed: [message: string]; failed: [message: string]; refresh: [] }>()

const titles = {
  details: '配送任务详情',
  edit: '编辑配送任务',
  cancel: '取消配送任务',
  delete: '删除配送任务',
}
const mode = ref<keyof typeof titles>('details')
const open = ref(false)
const busy = ref(false)
const showReasonError = ref(false)
const versionConflict = ref(false)
const reason = ref('')
const canEdit = computed(
  () => props.task.status === 'pending_ready' || props.task.status === 'ready',
)
const cancelledByLabel = computed(() => {
  const { cancelledByUsername, cancelledByName } = props.task
  if (cancelledByUsername && cancelledByName) {
    return `${cancelledByUsername}（${cancelledByName}）`
  }
  return cancelledByUsername || cancelledByName || '—'
})
const invalidReason = computed(() => showReasonError.value && !reason.value.trim())

function showMode(next: keyof typeof titles) {
  mode.value = next
  showReasonError.value = false
  versionConflict.value = false
  reason.value = ''
}

function setOpen(next: boolean) {
  if (busy.value) return
  if (next) showMode('details')
  open.value = next
}

async function runAction(action: () => Promise<unknown>, success: string, fallback: string) {
  if (busy.value || versionConflict.value) return
  busy.value = true

  try {
    await action()
    open.value = false
    emit('changed', success)
  } catch (error) {
    emit('failed', errorMessage(error, fallback))
    versionConflict.value = error instanceof ApiError && error.code === 'DATA_VERSION_CONFLICT'
  } finally {
    busy.value = false
  }
}

function saveTask(values: TaskFormValues) {
  const { id, version } = props.task
  return runAction(() => updateTask(id, version, values), t('任务已保存。'), t('保存任务失败。'))
}

function confirmReady() {
  const { id, version } = props.task
  return runAction(() => markTaskReady(id, version), t('任务已备齐。'), t('确认备齐失败。'))
}

function confirmCancel() {
  const cancellationReason = reason.value.trim()
  if (!cancellationReason) {
    showReasonError.value = true
    return
  }
  const { id, version } = props.task
  return runAction(
    () => cancelTask(id, version, cancellationReason),
    t('任务已取消。'),
    t('取消任务失败。'),
  )
}

function confirmDelete() {
  const { id, version } = props.task
  return runAction(() => deleteTask(id, version), t('任务已删除。'), t('删除任务失败。'))
}

function refreshTask() {
  open.value = false
  emit('refresh')
}
</script>

<template>
  <Dialog :open="open" @update:open="setOpen">
    <DialogTrigger as-child>
      <Button
        variant="outline"
        size="sm"
        :disabled="disabled"
        :aria-label="t`查看任务 ${task.displayCode} 的详情`"
      >
        {{ t('详情') }}
      </Button>
    </DialogTrigger>

    <DialogContent class="max-h-[calc(100dvh-2rem)] overflow-y-auto sm:max-w-xl">
      <DialogHeader class="pe-8">
        <DialogTitle>{{ t(titles[mode]) }}</DialogTitle>
        <DialogDescription>{{ task.displayCode }}</DialogDescription>
      </DialogHeader>

      <TaskForm
        v-if="mode === 'edit'"
        :task="task"
        :busy="busy"
        :blocked="versionConflict"
        @submit="saveTask"
        @close="showMode('details')"
      />

      <template v-else-if="mode === 'details'">
        <dl class="grid gap-3 sm:grid-cols-2">
          <div>
            <dt class="text-gray-500 dark:text-gray-400">{{ t('发出仓库') }}</dt>
            <dd>{{ task.warehouseName || '—' }}</dd>
          </div>
          <div>
            <dt class="text-gray-500 dark:text-gray-400">{{ t('任务状态') }}</dt>
            <dd>
              <Badge :color="taskStatuses[task.status].color" size="sm">{{
                t(taskStatuses[task.status].label)
              }}</Badge>
            </dd>
          </div>
          <div>
            <dt class="text-gray-500 dark:text-gray-400">{{ t('收货门店') }}</dt>
            <dd>{{ task.storeNameSnapshot }}</dd>
          </div>
          <div>
            <dt class="text-gray-500 dark:text-gray-400">{{ t('外部任务编号') }}</dt>
            <dd>{{ task.externalTaskNo || '—' }}</dd>
          </div>
          <div class="sm:col-span-2">
            <dt class="text-gray-500 dark:text-gray-400">{{ t('配送地址（门店地址）') }}</dt>
            <dd>{{ task.deliveryAddress || '—' }}</dd>
          </div>
          <div class="sm:col-span-2">
            <dt class="text-gray-500 dark:text-gray-400">{{ t('备注') }}</dt>
            <dd class="whitespace-pre-wrap">{{ task.remark || '—' }}</dd>
          </div>
          <template v-if="task.status === 'cancelled'">
            <div class="sm:col-span-2">
              <dt class="text-gray-500 dark:text-gray-400">{{ t('取消原因') }}</dt>
              <dd class="whitespace-pre-wrap">{{ task.cancelReason || '—' }}</dd>
            </div>
            <div v-if="task.cancelledAt">
              <dt class="text-gray-500 dark:text-gray-400">{{ t('取消时间（北京时间）') }}</dt>
              <dd>{{ formatTaskDateTime(task.cancelledAt) }}</dd>
            </div>
            <div>
              <dt class="text-gray-500 dark:text-gray-400">{{ t('取消操作人') }}</dt>
              <dd>{{ cancelledByLabel }}</dd>
            </div>
          </template>
        </dl>

        <DialogFooter v-if="!versionConflict && (canEdit || task.deletable)" class="flex-wrap">
          <Button v-if="canEdit" variant="outline" :disabled="busy" @click="showMode('edit')">{{
            t('编辑')
          }}</Button>
          <Button v-if="canEdit" variant="outline" :disabled="busy" @click="showMode('cancel')">{{
            t('取消任务')
          }}</Button>
          <Button
            v-if="task.deletable"
            variant="destructive"
            :disabled="busy"
            @click="showMode('delete')"
            >{{ t('删除') }}</Button
          >
          <Button v-if="task.status === 'pending_ready'" :disabled="busy" @click="confirmReady">
            {{ busy ? t('提交中…') : t('确认备齐') }}
          </Button>
        </DialogFooter>
      </template>

      <form
        v-else
        class="space-y-4"
        @submit.prevent="mode === 'cancel' ? confirmCancel() : confirmDelete()"
      >
        <Field v-if="mode === 'cancel'">
          <FieldLabel for="task-cancel-reason">{{ t('取消原因') }}</FieldLabel>
          <Textarea
            id="task-cancel-reason"
            v-model="reason"
            required
            maxlength="200"
            :disabled="busy"
            :aria-invalid="invalidReason || undefined"
            :aria-describedby="invalidReason ? 'task-cancel-reason-error' : undefined"
          />
          <FieldError v-if="invalidReason" id="task-cancel-reason-error" class="text-xs">
            {{ t('请输入取消原因。') }}
          </FieldError>
        </Field>
        <p v-else>{{ t('确认永久删除这条配送任务？') }}</p>

        <DialogFooter v-if="!versionConflict">
          <Button variant="outline" :disabled="busy" @click="showMode('details')">{{
            t('返回')
          }}</Button>
          <Button type="submit" variant="destructive" :disabled="busy">
            {{ busy ? t('提交中…') : mode === 'cancel' ? t('确认取消任务') : t('确认删除') }}
          </Button>
        </DialogFooter>
      </form>

      <div v-if="versionConflict" class="space-y-2">
        <FeedbackNotice :message="t('任务已更新，请刷新列表后再操作。')" />
        <Button variant="outline" @click="refreshTask">{{ t('刷新任务列表') }}</Button>
      </div>
    </DialogContent>
  </Dialog>
</template>
