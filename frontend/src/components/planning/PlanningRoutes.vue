<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { PlanningRoute } from '@/api/planningJobs'
import EmptyTableRow from '@/components/common/EmptyTableRow.vue'
import FeedbackNotice from '@/components/common/FeedbackNotice.vue'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PlanningRouteMap from './PlanningRouteMap.vue'
import {
  listTableClasses,
  Table,
  TableBody,
  TableCell,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { XIcon } from '@/icons/layout'
import { t } from '@/i18n'
import { formatReceiveTime, formatTaskDateTime } from '@/utils/taskTime'

const props = defineProps<{
  routes: PlanningRoute[]
  jobId?: number
  batchId?: number
  showRoutes: boolean
  noneAssigned?: boolean
}>()
const selectedVehicleId = ref('all')
const detailVehicleId = ref<number | null>(null)
const detailVehicleRoute = computed(() =>
  props.routes.find((route) => route.vehicleId === detailVehicleId.value),
)
const routeDetailsOpen = computed({
  get: () => !!detailVehicleRoute.value,
  set: (open: boolean) => {
    if (!open) detailVehicleId.value = null
  },
})
const taskLabels = computed(() =>
  Object.fromEntries(
    props.routes.flatMap((route) =>
      route.stops.map((stop) => [stop.taskId, stop.taskDisplayCode || '']),
    ),
  ),
)
watch(
  () => [props.jobId, props.batchId],
  () => {
    selectedVehicleId.value = 'all'
    detailVehicleId.value = null
  },
)
watch(
  () => props.routes,
  (routes) => {
    if (!routes.some((route) => String(route.vehicleId) === selectedVehicleId.value))
      selectedVehicleId.value = 'all'
  },
)
</script>

<template>
  <ComponentCard :title="t('路线地图')">
    <template v-if="$slots['header-actions']" #header-actions
      ><slot name="header-actions"
    /></template>
    <div class="grid items-start gap-6 xl:grid-cols-[minmax(0,1fr)_17rem]">
      <div class="min-w-0 space-y-2">
        <PlanningRouteMap
          :job-id="jobId"
          :batch-id="batchId"
          :selected-vehicle="selectedVehicleId"
          :show-routes="showRoutes"
          :task-labels="taskLabels"
        />
        <FeedbackNotice
          v-if="noneAssigned"
          variant="warning"
          :message="t('计算完成，未安排任何任务。')"
        />
      </div>
      <div class="min-w-0">
        <Button
          variant="outline"
          size="lg"
          class="mb-3 h-12 w-full bg-gray-100 text-base font-semibold text-gray-700 hover:bg-gray-200 dark:bg-gray-800 dark:text-gray-200 dark:hover:bg-gray-700"
          :class="selectedVehicleId === 'all' ? 'border-gray-400 dark:border-gray-500' : undefined"
          :disabled="!routes.length"
          :aria-pressed="selectedVehicleId === 'all'"
          @click="selectedVehicleId = 'all'"
        >
          Select All
        </Button>
        <p v-if="!routes.length" class="text-sm text-gray-500 dark:text-gray-400">
          {{ t('暂无数据') }}
        </p>
        <ol v-else class="divide-y divide-gray-100 dark:divide-gray-800">
          <li
            v-for="(item, index) in routes"
            :key="item.vehicleId"
            class="flex cursor-pointer items-center justify-between gap-2 rounded-lg px-2.5 py-3"
            :class="
              selectedVehicleId === String(item.vehicleId)
                ? 'bg-brand-50 dark:bg-brand-500/10'
                : 'hover:bg-gray-50 dark:hover:bg-white/5'
            "
            @click="selectedVehicleId = String(item.vehicleId)"
          >
            <Button
              variant="ghost"
              :aria-pressed="selectedVehicleId === String(item.vehicleId)"
              class="h-auto min-w-0 flex-1 justify-start rounded-none px-0 py-0 text-start hover:bg-transparent dark:hover:bg-transparent"
            >
              <span class="min-w-0 flex-1 space-y-1">
                <span
                  class="block truncate text-sm font-medium text-gray-800 dark:text-white/90"
                  :title="`${index + 1}. ${item.vehiclePlateNumber || '—'} - ${item.driverName || '—'}`"
                >
                  {{ index + 1 }}. {{ item.vehiclePlateNumber || '—' }} -
                  {{ item.driverName || '—' }}
                </span>
                <span class="block text-xs tabular-nums text-gray-500 dark:text-gray-400">
                  {{ t`${(item.distanceMeters / 1000).toFixed(2)} 公里` }}
                </span>
              </span>
            </Button>
            <Button
              variant="outline"
              size="xs"
              class="h-7 shrink-0 px-2.5 text-xs"
              @click.stop="detailVehicleId = item.vehicleId"
              >{{ t('详情') }}</Button
            >
          </li>
        </ol>
      </div>
    </div>
  </ComponentCard>
  <Dialog v-model:open="routeDetailsOpen">
    <DialogContent placement="right" :show-close-button="false">
      <template v-if="detailVehicleRoute">
        <DialogHeader class="flex-row items-center justify-between gap-3">
          <DialogTitle class="min-w-0 break-words"
            >{{ detailVehicleRoute.vehiclePlateNumber || '—' }} -
            {{ detailVehicleRoute.driverName || '—' }}</DialogTitle
          >
          <DialogClose as-child
            ><Button variant="ghost" size="icon-sm" :aria-label="t('关闭')"
              ><XIcon aria-hidden="true" /></Button
          ></DialogClose>
          <DialogDescription class="sr-only">{{ t('任务') }}</DialogDescription>
        </DialogHeader>
        <dl class="grid gap-4 text-sm sm:grid-cols-2 xl:grid-cols-4">
          <div
            v-for="entry in [
              [t('预计返仓时间'), formatTaskDateTime(detailVehicleRoute.returnAt)],
              [t('总里程'), t`${(detailVehicleRoute.distanceMeters / 1000).toFixed(2)} 公里`],
              ...(detailVehicleRoute.totalWeightKg !== undefined
                ? [[t('重量'), `${detailVehicleRoute.totalWeightKg} kg`]]
                : []),
              ...(detailVehicleRoute.totalVolumeM3 !== undefined
                ? [[t('体积'), `${detailVehicleRoute.totalVolumeM3} m³`]]
                : []),
            ]"
            :key="entry[0]"
            class="space-y-1"
          >
            <dt class="text-gray-500 dark:text-gray-400">{{ entry[0] }}</dt>
            <dd class="font-medium tabular-nums text-gray-800 dark:text-white/90">
              {{ entry[1] }}
            </dd>
          </div>
        </dl>
        <div :class="listTableClasses.container">
          <Table :class="listTableClasses.table">
            <TableHeader :class="listTableClasses.header">
              <TableRow class="whitespace-nowrap">
                <TableCell
                  v-for="column in [
                    '顺序',
                    '任务',
                    ...(batchId ? ['收货门店'] : []),
                    '到达',
                    '开始服务',
                    '离开',
                  ]"
                  :key="column"
                  is-header
                  scope="col"
                  :class="listTableClasses.headerCell"
                  >{{ t(column) }}</TableCell
                >
              </TableRow>
            </TableHeader>
            <TableBody :class="listTableClasses.body">
              <EmptyTableRow v-if="!detailVehicleRoute.stops.length" :colspan="batchId ? 6 : 5" />
              <TableRow
                v-for="(stop, index) in detailVehicleRoute.stops"
                :key="stop.taskId"
                class="whitespace-nowrap tabular-nums"
              >
                <TableCell :class="listTableClasses.cell">{{
                  stop.sequenceNo ?? index + 1
                }}</TableCell>
                <TableCell :class="listTableClasses.cell" class="font-medium">{{
                  stop.taskDisplayCode || '—'
                }}</TableCell>
                <TableCell v-if="batchId" :class="listTableClasses.cell">
                  <span
                    class="block max-w-48 truncate"
                    :title="stop.taskSnapshot?.storeNameSnapshot"
                    >{{ stop.taskSnapshot?.storeNameSnapshot || '—' }}</span
                  >
                </TableCell>
                <TableCell
                  v-for="(time, timeIndex) in [
                    stop.arrivalAt,
                    stop.serviceStartAt,
                    stop.departureAt,
                  ]"
                  :key="timeIndex"
                  :class="listTableClasses.cell"
                  >{{ formatReceiveTime(time) }}</TableCell
                >
              </TableRow>
            </TableBody>
          </Table>
        </div>
      </template>
    </DialogContent>
  </Dialog>
</template>
