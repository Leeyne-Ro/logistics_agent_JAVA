<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { PlanningRoute } from '@/api/planningJobs'
import EmptyTableRow from '@/components/common/EmptyTableRow.vue'
import FeedbackNotice from '@/components/common/FeedbackNotice.vue'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PlanningRouteMap from './PlanningRouteMap.vue'
import { Field, FieldLabel } from '@/components/ui/field'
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
const selectedVehicle = ref('all')
const detailVehicle = ref<number | null>(null)
const detailRoute = computed(() =>
  props.routes.find((route) => route.vehicleId === detailVehicle.value),
)
const detailOpen = computed({
  get: () => !!detailRoute.value,
  set: (open: boolean) => {
    if (!open) detailVehicle.value = null
  },
})
const visibleRoutes = computed(() =>
  props.routes.filter(
    (route) => selectedVehicle.value === 'all' || String(route.vehicleId) === selectedVehicle.value,
  ),
)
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
    selectedVehicle.value = 'all'
    detailVehicle.value = null
  },
)
watch(
  () => props.routes,
  (routes) => {
    if (!routes.some((route) => String(route.vehicleId) === selectedVehicle.value))
      selectedVehicle.value = 'all'
  },
)
</script>

<template>
  <ComponentCard :title="t('路线地图')">
    <template v-if="$slots['header-actions']" #header-actions
      ><slot name="header-actions"
    /></template>
    <Field v-if="routes.length > 1" class="max-w-xs">
      <FieldLabel for="route-vehicle">{{ t('车辆') }}</FieldLabel>
      <Select v-model="selectedVehicle">
        <SelectTrigger id="route-vehicle"
          ><SelectValue>{{
            selectedVehicle === 'all'
              ? t('全部车辆')
              : routes.find((item) => String(item.vehicleId) === selectedVehicle)
                  ?.vehiclePlateNumber || '—'
          }}</SelectValue></SelectTrigger
        >
        <SelectContent>
          <SelectItem value="all">{{ t('全部车辆') }}</SelectItem>
          <SelectItem v-for="item in routes" :key="item.vehicleId" :value="String(item.vehicleId)">
            {{ item.vehiclePlateNumber || '—' }}
          </SelectItem>
        </SelectContent>
      </Select>
    </Field>
    <div class="grid items-start gap-6 xl:grid-cols-[minmax(0,1fr)_17rem]">
      <div class="min-w-0 space-y-2">
        <PlanningRouteMap
          :job-id="jobId"
          :batch-id="batchId"
          :selected-vehicle="selectedVehicle"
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
        <p v-if="!visibleRoutes.length" class="text-sm text-gray-500 dark:text-gray-400">
          {{ t('暂无数据') }}
        </p>
        <ol v-else class="divide-y divide-gray-100 dark:divide-gray-800">
          <li
            v-for="item in visibleRoutes"
            :key="item.vehicleId"
            class="flex items-center justify-between gap-3 py-3 first:pt-0 last:pb-0"
          >
            <div class="min-w-0 flex-1 space-y-1">
              <p
                class="truncate text-sm font-medium text-gray-800 dark:text-white/90"
                :title="`${routes.indexOf(item) + 1}. ${item.vehiclePlateNumber || '—'} - ${item.driverName || '—'}`"
              >
                {{ routes.indexOf(item) + 1 }}. {{ item.vehiclePlateNumber || '—' }} -
                {{ item.driverName || '—' }}
              </p>
              <p class="text-xs tabular-nums text-gray-500 dark:text-gray-400">
                {{ t`${(item.distanceMeters / 1000).toFixed(2)} 公里` }}
              </p>
            </div>
            <Button
              variant="outline"
              size="sm"
              class="shrink-0"
              @click="detailVehicle = item.vehicleId"
              >{{ t('详情') }}</Button
            >
          </li>
        </ol>
      </div>
    </div>
  </ComponentCard>
  <Dialog v-model:open="detailOpen">
    <DialogContent placement="right" :show-close-button="false">
      <template v-if="detailRoute">
        <DialogHeader class="flex-row items-center justify-between gap-3">
          <DialogTitle class="min-w-0 break-words"
            >{{ detailRoute.vehiclePlateNumber || '—' }} -
            {{ detailRoute.driverName || '—' }}</DialogTitle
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
              [t('预计返仓时间'), formatTaskDateTime(detailRoute.returnAt)],
              [t('总里程'), t`${(detailRoute.distanceMeters / 1000).toFixed(2)} 公里`],
              ...(detailRoute.totalWeightKg !== undefined
                ? [[t('重量'), `${detailRoute.totalWeightKg} kg`]]
                : []),
              ...(detailRoute.totalVolumeM3 !== undefined
                ? [[t('体积'), `${detailRoute.totalVolumeM3} m³`]]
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
              <EmptyTableRow v-if="!detailRoute.stops.length" :colspan="batchId ? 6 : 5" />
              <TableRow
                v-for="(stop, index) in detailRoute.stops"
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
