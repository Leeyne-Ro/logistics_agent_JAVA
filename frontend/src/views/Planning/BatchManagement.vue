<script setup lang="ts">
import {onUnmounted, ref, watch} from 'vue'
import {useRoute} from 'vue-router'
import {errorMessage} from '@/api/client'
import {listPlanningJobs, type PlanningJob, type PlanningStatus} from '@/api/planningJobs'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import {Alert, AlertDescription} from '@/components/ui/alert'
import {Badge} from '@/components/ui/badge'
import {Button} from '@/components/ui/button'
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import {Pagination, PaginationContent, PaginationItem} from '@/components/ui/pagination'
import {
  listTableClasses,
  Table,
  TableBody,
  TableCell,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import {locale, t} from '@/i18n'
import {XIcon} from '@/icons/layout'
import {formatTaskDateTime} from '@/utils/taskTime'

const labels = {
  queued: {label: '排队中', color: 'gray'},
  running: {label: '规划中', color: 'info'},
  succeeded: {label: '计算成功', color: 'success'},
  failed: {label: '计算失败', color: 'error'},
} as const satisfies Record<PlanningStatus, unknown>

const batchColumns = ['批次编号', '发出仓库', '配送日期', '计划出发时间', '状态', '操作']

const route = useRoute()
const open = ref(route.query.records === '1')
const records = ref<PlanningJob[]>([])
const page = ref(1)
const totalPages = ref(0)
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
let request: AbortController | undefined
let timer: ReturnType<typeof setTimeout> | undefined

function stopRefresh() {
  clearTimeout(timer)
  request?.abort()
  request = undefined
}

async function load(targetPage = page.value, background = false) {
  stopRefresh()
  const current = new AbortController()
  request = current
  loading.value = !background
  loadError.value = ''
  try {
    const result = await listPlanningJobs(targetPage, current.signal)
    if (current.signal.aborted) return
    records.value = result.records
    totalPages.value = result.totalPages
    total.value = result.total
    page.value = targetPage

    if (
      open.value &&
      records.value.some(({status}) => status === 'queued' || status === 'running')
    ) {
      timer = setTimeout(() => void load(targetPage, true), 3000)
    }
  } catch (error) {
    if (!current.signal.aborted) loadError.value = errorMessage(error, t('无法加载规划记录。'))
  } finally {
    if (request === current) loading.value = false
  }
}

watch(
  open,
  (visible) => {
    if (visible) void load(1)
    else stopRefresh()
  },
  {immediate: true},
)
watch(locale, () => {
  if (open.value) void load(page.value)
})
onUnmounted(stopRefresh)
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('批次管理')"/>
    <Dialog v-model:open="open">
      <ComponentCard :title="t('配送批次')">
        <template #header-actions>
          <DialogTrigger as-child
          >
            <Button>{{ t('规划记录') }}</Button>
          </DialogTrigger
          >
        </template>

        <div :class="listTableClasses.container">
          <Table :class="listTableClasses.table">
            <TableHeader :class="listTableClasses.header">
              <TableRow class="whitespace-nowrap">
                <TableCell
                  v-for="column in batchColumns"
                  :key="column"
                  is-header
                  scope="col"
                  :class="listTableClasses.headerCell"
                >
                  {{ t(column) }}
                </TableCell>
              </TableRow>
            </TableHeader>
            <TableBody :class="listTableClasses.body">
              <TableRow>
                <TableCell
                  :colspan="batchColumns.length"
                  class="px-4 py-6 text-center text-gray-500 dark:text-gray-400"
                >
                  {{ t('暂无已采用的配送批次。') }}
                </TableCell>
              </TableRow>
            </TableBody>
          </Table>
        </div>
      </ComponentCard>
      <DialogContent placement="right" :show-close-button="false">
        <DialogHeader class="flex-row items-center justify-between">
          <DialogTitle>{{ t('规划记录') }}</DialogTitle>
          <div class="flex items-center gap-2">
            <Button variant="outline" size="sm" :disabled="loading" @click="load()">{{
                t('刷新')
              }}
            </Button>
            <DialogClose as-child>
              <Button variant="ghost" size="icon-sm" :aria-label="t('关闭')">
                <XIcon aria-hidden="true"/>
              </Button>
            </DialogClose>
          </div>
        </DialogHeader>

        <Alert v-if="loadError" variant="destructive">
          <AlertDescription>{{ loadError }}</AlertDescription>
        </Alert>
        <p v-if="loading" role="status" class="text-sm text-gray-500 dark:text-gray-400">
          {{ t('正在加载…') }}
        </p>
        <p
          v-else-if="!records.length && !loadError"
          class="py-6 text-center text-sm text-gray-500 dark:text-gray-400"
        >
          {{ t('暂无规划记录。') }}
        </p>

        <div v-if="records.length" :class="listTableClasses.container" :aria-busy="loading">
          <Table :class="listTableClasses.table">
            <TableHeader :class="listTableClasses.header"
            >
              <TableRow class="whitespace-nowrap">
                <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
                    t('作业')
                  }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
                    t('发出仓库')
                  }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
                    t('配送日期')
                  }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
                    t('提交人')
                  }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
                    t('提交时间')
                  }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
                    t('任务数')
                  }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
                    t('状态')
                  }}
                </TableCell>
                <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
                    t('操作')
                  }}
                </TableCell>
              </TableRow>
            </TableHeader
            >
            <TableBody :class="listTableClasses.body">
              <TableRow v-for="job in records" :key="job.jobId">
                <TableCell :class="listTableClasses.cell" class="font-medium whitespace-nowrap"
                >#{{ job.jobId }}
                </TableCell
                >
                <TableCell :class="listTableClasses.cell">{{ job.warehouseName || '—' }}</TableCell>
                <TableCell :class="listTableClasses.cell">{{ job.businessDate }}</TableCell>
                <TableCell :class="listTableClasses.cell">{{
                    job.requestedByName || '—'
                  }}
                </TableCell>
                <TableCell :class="listTableClasses.cell" class="whitespace-nowrap">{{
                    formatTaskDateTime(job.createdAt)
                  }}
                </TableCell>
                <TableCell :class="listTableClasses.cell">{{ job.taskCount }}</TableCell>
                <TableCell :class="listTableClasses.cell">
                  <Badge :color="labels[job.status].color" size="sm">{{
                      t(labels[job.status].label)
                    }}
                  </Badge>
                </TableCell>
                <TableCell :class="listTableClasses.cell">
                  <Button
                    v-if="job.status === 'succeeded' || job.status === 'failed'"
                    as-child
                    variant="outline"
                    size="sm"
                  >
                    <RouterLink :to="{ name: 'PlanningResult', params: { jobId: job.jobId } }">{{
                        t('查看结果')
                      }}
                    </RouterLink>
                  </Button>
                </TableCell>
              </TableRow>
            </TableBody>
          </Table>
        </div>

        <div
          v-if="records.length"
          class="flex flex-wrap items-center justify-between gap-x-4 gap-y-2"
        >
          <p class="text-sm text-gray-500 dark:text-gray-400">
            {{ t('共') }} {{ total }} {{ t('条记录') }}
          </p>
          <Pagination
            v-if="totalPages > 1"
            class="m-0 ms-auto w-auto"
            :aria-label="t('规划记录分页')"
          >
            <PaginationContent class="gap-3">
              <PaginationItem>
                <Button
                  variant="outline"
                  size="sm"
                  :disabled="loading || page <= 1"
                  @click="load(page - 1)"
                >
                  {{ t('上一页') }}
                </Button>
              </PaginationItem>
              <PaginationItem class="text-sm text-gray-500 dark:text-gray-400">
                {{ t('第') }} {{ page }} / {{ totalPages }} {{ t('页') }}
              </PaginationItem>
              <PaginationItem>
                <Button
                  variant="outline"
                  size="sm"
                  :disabled="loading || page >= totalPages"
                  @click="load(page + 1)"
                >
                  {{ t('下一页') }}
                </Button>
              </PaginationItem>
            </PaginationContent>
          </Pagination>
        </div>
      </DialogContent>
    </Dialog>
  </AdminLayout>
</template>
