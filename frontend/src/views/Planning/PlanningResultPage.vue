<script setup lang="ts">
import {computed, ref, watch} from 'vue'
import {useRoute} from 'vue-router'
import {errorMessage} from '@/api/client'
import {getPlanningJobResult, type PlanningResult} from '@/api/planningJobs'
import {currentUser} from '@/api/session'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import PlanningRouteMap from '@/components/planning/PlanningRouteMap.vue'
import TaskTable from '@/components/tasks/TaskTable.vue'
import {Alert, AlertDescription, AlertTitle} from '@/components/ui/alert'
import {Button} from '@/components/ui/button'
import {Field, FieldLabel} from '@/components/ui/field'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import {
  listTableClasses,
  Table,
  TableBody,
  TableCell,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import {locale, t} from '@/i18n'
import {ArrowLeftIcon} from '@/icons/layout'
import {formatReceiveTime, formatTaskDateTime} from '@/utils/taskTime'

const route = useRoute()
const result = ref<PlanningResult | null>(null)
const loadError = ref('')
const loading = ref(false)
const selectedVehicle = ref('all')
const jobId = computed(() => Number(route.params.jobId))
const unassignedTasks = computed(() => result.value?.unassignedTasks ?? [])
const routes = computed(() =>
  (result.value?.routes ?? []).filter(
    (item) => selectedVehicle.value === 'all' || selectedVehicle.value === String(item.vehicleId),
  ),
)

watch(
  [jobId, locale],
  async ([id], previous, onCleanup) => {
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    loading.value = true
    loadError.value = ''
    if (id !== previous?.[0]) {
      result.value = null
      selectedVehicle.value = 'all'
    }
    try {
      const loaded = await getPlanningJobResult(id, controller.signal)
      if (!controller.signal.aborted) result.value = loaded
    } catch (error) {
      if (!controller.signal.aborted) {
        result.value = null
        loadError.value = errorMessage(error, t('无法加载规划结果。'))
      }
    } finally {
      if (!controller.signal.aborted) loading.value = false
    }
  },
  {immediate: true},
)
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('规划结果')">
      <template #title-start>
        <Button as-child variant="ghost" size="icon-sm">
          <RouterLink
            :to="{ name: 'Batches', query: { records: '1' } }"
            :aria-label="t('返回规划记录')"
          >
            <ArrowLeftIcon aria-hidden="true" class="rtl:rotate-180"/>
          </RouterLink>
        </Button>
      </template>
    </PageBreadcrumb>

    <div class="space-y-6">
      <Alert v-if="loadError" variant="destructive">
        <AlertDescription>{{ loadError }}</AlertDescription>
      </Alert>
      <p v-if="loading" role="status">{{ t('正在加载…') }}</p>

      <ComponentCard :title="t('路线地图')">
        <Field
          v-if="result && result.status !== 'failed' && result.routes.length > 1"
          class="max-w-xs"
        >
          <FieldLabel for="result-vehicle">{{ t('车辆') }}</FieldLabel>
          <Select v-model="selectedVehicle">
            <SelectTrigger id="result-vehicle">
              <SelectValue/>
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="all">{{ t('全部车辆') }}</SelectItem>
              <SelectItem
                v-for="item in result.routes"
                :key="item.vehicleId"
                :value="String(item.vehicleId)"
              >
                {{ item.vehiclePlateNumber || '—' }}
              </SelectItem>
            </SelectContent>
          </Select>
        </Field>
        <div class="space-y-2">
          <PlanningRouteMap
            :job-id="jobId"
            :selected-vehicle="selectedVehicle"
            :show-routes="
              !!result &&
              result.status !== 'failed' &&
              result.source === 'amap_driving' &&
              result.routes.length > 0
            "
          />
          <p
            v-if="
              result &&
              result.status !== 'failed' &&
              !result.routes.length &&
              result.unassignedTaskIds.length
            "
            role="status"
            class="text-start text-xs text-error-600 dark:text-error-400"
          >
            {{ t('计算完成，未安排任何任务。') }}
          </p>
        </div>
      </ComponentCard>

      <template v-if="result">
        <Alert v-if="result.status === 'failed'" variant="destructive">
          <AlertTitle>{{ t('计算失败') }}</AlertTitle>
          <AlertDescription>{{ result.errorMessage }}</AlertDescription>
        </Alert>

        <ComponentCard
          v-for="item in routes"
          :key="item.vehicleId"
          :title="item.vehiclePlateNumber + ' - ' + item.driverName || '—'"
        >
          <dl class="grid gap-4 text-sm sm:grid-cols-2">
            <div class="space-y-1">
              <dt class="text-gray-500 dark:text-gray-400">{{ t('预计返仓时间') }}</dt>
              <dd class="font-medium text-gray-800 dark:text-white/90">
                {{ formatTaskDateTime(item.returnAt) }}
              </dd>
            </div>
            <div class="space-y-1">
              <dt class="text-gray-500 dark:text-gray-400">{{ t('总里程') }}</dt>
              <dd class="font-medium tabular-nums text-gray-800 dark:text-white/90">
                {{ t`${item.distanceMeters / 1000} 公里` }}
              </dd>
            </div>
          </dl>

          <div :class="listTableClasses.container">
            <Table :class="listTableClasses.table">
              <TableHeader :class="listTableClasses.header"
              >
                <TableRow class="whitespace-nowrap">
                  <TableCell
                    is-header
                    scope="col"
                    :class="listTableClasses.headerCell"
                    class="w-20"
                  >{{ t('顺序') }}
                  </TableCell
                  >
                  <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
                      t('任务')
                    }}
                  </TableCell>
                  <TableCell is-header scope="col" :class="listTableClasses.headerCell">
                    {{t('时间线 （到店 - 开始服务 - 离店）')}}
                  </TableCell>
                </TableRow>
              </TableHeader
              >
              <TableBody :class="listTableClasses.body">
                <TableRow
                  v-for="(stop, index) in item.stops"
                  :key="stop.taskId"
                  class="whitespace-nowrap tabular-nums"
                >
                  <TableCell :class="listTableClasses.cell">{{ index + 1 }}</TableCell>
                  <TableCell :class="listTableClasses.cell" class="font-medium">
                    {{
                      stop.taskDisplayCode || '—'
                    }}
                  </TableCell>
                  <TableCell :class="listTableClasses.cell">
                     {{formatReceiveTime(stop.arrivalAt)}} / {{formatReceiveTime(stop.serviceStartAt)}} / {{formatReceiveTime(stop.departureAt)}}
                  </TableCell>
                </TableRow>
              </TableBody>
            </Table>
          </div>
        </ComponentCard>

        <ComponentCard :title="t('未安排任务')">
          <TaskTable
            :tasks="unassignedTasks"
            :show-warehouse="currentUser?.role === 'system_admin'"
          >
            <template #reason="{ task }">
              <span class="block min-w-48 max-w-sm">{{
                  result.unassignedReasons?.[String(task.id)] || t('本次搜索未安排')
                }}</span>
            </template>
          </TaskTable>
          <p
            v-if="
              unassignedTasks.length < result.unassignedTaskIds.length ||
              (result.status === 'failed' && !unassignedTasks.length)
            "
          >
            {{ t('未能读取本次任务清单。') }}
          </p>
          <p v-else-if="!result.unassignedTaskIds.length">{{ t('全部任务已安排。') }}</p>
        </ComponentCard>
      </template>
    </div>
  </AdminLayout>
</template>
