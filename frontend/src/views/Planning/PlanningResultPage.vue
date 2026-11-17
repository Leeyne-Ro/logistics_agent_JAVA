<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { errorMessage } from '@/api/client'
import { getPlanningJobResult, type PlanningResult } from '@/api/planningJobs'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Field, FieldLabel } from '@/components/ui/field'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import { Table, TableBody, TableCell, TableHeader, TableRow } from '@/components/ui/table'
import { locale, t } from '@/i18n'
import { ArrowLeftIcon } from '@/icons/layout'
import { formatReceiveTime, formatTaskDateTime } from '@/utils/taskTime'

const route = useRoute()
const result = ref<PlanningResult | null>(null)
const loadError = ref('')
const loading = ref(false)
const selectedVehicle = ref('all')
const routes = computed(() =>
  (result.value?.routes ?? []).filter(
    (item) => selectedVehicle.value === 'all' || selectedVehicle.value === String(item.vehicleId),
  ),
)

watch(
  [() => route.params.jobId, locale],
  async ([id], _previous, onCleanup) => {
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    loading.value = true
    loadError.value = ''
    const jobId = Number(id)
    try {
      result.value = await getPlanningJobResult(jobId, controller.signal)
    } catch (error) {
      if (!controller.signal.aborted) {
        result.value = null
        loadError.value = errorMessage(error, t('无法加载规划结果。'))
      }
    } finally {
      if (!controller.signal.aborted) loading.value = false
    }
  },
  { immediate: true },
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
            <ArrowLeftIcon aria-hidden="true" class="rtl:rotate-180" />
          </RouterLink>
        </Button>
      </template>
    </PageBreadcrumb>

    <div class="space-y-6">
      <Alert v-if="loadError" variant="destructive"
        ><AlertDescription>{{ loadError }}</AlertDescription></Alert
      >
      <p v-if="loading" role="status">{{ t('正在加载…') }}</p>

      <template v-if="result">
        <Alert v-if="result.status === 'failed'" variant="destructive">
          <AlertTitle>{{ t('计算失败') }}</AlertTitle>
          <AlertDescription>{{ result.errorMessage }}</AlertDescription>
        </Alert>
        <ComponentCard v-else :title="t('路线地图')">
          <Alert
            ><AlertDescription>{{ t('暂无道路地图。') }}</AlertDescription></Alert
          >
        </ComponentCard>

        <Field v-if="result.routes.length > 1" class="max-w-xs">
          <FieldLabel for="result-vehicle">{{ t('车辆') }}</FieldLabel>
          <Select v-model="selectedVehicle">
            <SelectTrigger id="result-vehicle"><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem value="all">{{ t('全部车辆') }}</SelectItem>
              <SelectItem
                v-for="item in result.routes"
                :key="item.vehicleId"
                :value="String(item.vehicleId)"
              >
                {{ t`车辆 #${item.vehicleId}` }}
              </SelectItem>
            </SelectContent>
          </Select>
        </Field>

        <ComponentCard
          v-for="item in routes"
          :key="item.vehicleId"
          :title="t`车辆 #${item.vehicleId}`"
        >
          <div class="flex flex-wrap gap-4">
            <span>{{ t`司机 #${item.driverId}` }}</span>
            <span>{{ t`返仓 ${formatTaskDateTime(item.returnAt)}` }}</span>
            <span>{{ t`${item.distanceMeters / 1000} 公里` }}</span>
          </div>
          <div class="overflow-x-auto">
            <Table>
              <TableHeader
                ><TableRow>
                  <TableCell is-header class="p-3">{{ t('顺序') }}</TableCell>
                  <TableCell is-header class="p-3">{{ t('任务') }}</TableCell>
                  <TableCell is-header class="p-3">{{ t('到达') }}</TableCell>
                  <TableCell is-header class="p-3">{{ t('开始服务') }}</TableCell>
                  <TableCell is-header class="p-3">{{ t('离开') }}</TableCell>
                </TableRow></TableHeader
              >
              <TableBody>
                <TableRow v-for="(stop, index) in item.stops" :key="stop.taskId">
                  <TableCell class="p-3">{{ index + 1 }}</TableCell>
                  <TableCell class="p-3">#{{ stop.taskId }}</TableCell>
                  <TableCell class="p-3">{{ formatReceiveTime(stop.arrivalAt) }}</TableCell>
                  <TableCell class="p-3">{{ formatReceiveTime(stop.serviceStartAt) }}</TableCell>
                  <TableCell class="p-3">{{ formatReceiveTime(stop.departureAt) }}</TableCell>
                </TableRow>
              </TableBody>
            </Table>
          </div>
        </ComponentCard>

        <ComponentCard :title="t('未安排任务')">
          <ul
            v-if="result.unassignedTaskIds.length"
            class="divide-y divide-gray-100 dark:divide-gray-800"
          >
            <li v-for="id in result.unassignedTaskIds" :key="id" class="py-3">#{{ id }}</li>
          </ul>
          <p v-else>
            {{ result.status === 'failed' ? t('未能读取本次任务清单。') : t('全部任务已安排。') }}
          </p>
        </ComponentCard>
      </template>
    </div>
  </AdminLayout>
</template>
