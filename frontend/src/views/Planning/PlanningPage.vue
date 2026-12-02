<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { errorMessage } from '@/api/client'
import { fetchAllPages } from '@/api/pagination'
import { currentUser } from '@/api/session'
import { listUsers, type ManagedUser } from '@/api/users'
import { listVehicles, type Vehicle } from '@/api/vehicles'
import { submitPlanningJob, type PlanningVehicleSelection } from '@/api/planningJobs'
import type { DeliveryTask } from '@/api/tasks'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import TaskTable from '@/components/tasks/TaskTable.vue'
import FeedbackNotice from '@/components/common/FeedbackNotice.vue'
import { Button } from '@/components/ui/button'
import { Field, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import { t } from '@/i18n'
import { ArrowLeftIcon } from '@/icons/layout'

const router = useRouter()
const controller = new AbortController()
const taskSelection = window.history.state?.planningSelection as
  { accountId: number; tasks: DeliveryTask[] } | undefined
const tasks = taskSelection?.accountId === currentUser.value?.id ? (taskSelection?.tasks ?? []) : []
const warehouseId = tasks[0]?.warehouseId
const departureTime = ref(tasks[0] ? `${tasks[0].businessDate}T08:00` : '')
let nextVehicleRowId = 0

function createVehicleRow() {
  return { id: ++nextVehicleRowId, vehicle: '', driver: '', latestReturnAt: '' }
}

const vehicleRows = ref([createVehicleRow()])
const vehicles = ref<Vehicle[]>([])
const drivers = ref<ManagedUser[]>([])
const loadingResources = ref(false)
const submittingPlan = ref(false)
const resourceLoadError = ref('')
const submitError = ref('')
let planningSubmission: { signature: string; key: string } | undefined

const canLoadResources = computed(() => currentUser.value?.role !== 'dispatcher')

async function loadResources() {
  if (!warehouseId || !canLoadResources.value || loadingResources.value) return
  loadingResources.value = true
  resourceLoadError.value = ''
  try {
    const [availableVehicles, availableDrivers] = await Promise.all([
      fetchAllPages((page) =>
        listVehicles({ page, keyword: '', enabled: true, warehouseId }, controller.signal),
      ),
      fetchAllPages((page) =>
        listUsers(
          { page, keyword: '', enabled: true, role: 'driver', warehouseId },
          controller.signal,
        ),
      ),
    ])
    vehicles.value = availableVehicles
    drivers.value = availableDrivers
  } catch (error) {
    if (!controller.signal.aborted)
      resourceLoadError.value = errorMessage(error, t('无法加载规划运力。'))
  } finally {
    loadingResources.value = false
  }
}

function shanghaiDateTime(value: string) {
  return `${value}:00+08:00`
}

function buildVehicleSelections(): PlanningVehicleSelection[] {
  return vehicleRows.value.map((row) => ({
    vehicleId: Number(row.vehicle),
    driverId: Number(row.driver),
    latestReturnAt: shanghaiDateTime(row.latestReturnAt),
  }))
}

async function submit() {
  if (
    submittingPlan.value ||
    loadingResources.value ||
    resourceLoadError.value ||
    !tasks.length ||
    !canLoadResources.value
  )
    return
  submitError.value = ''
  const plannedDepartureAt = shanghaiDateTime(departureTime.value)
  if (!(Date.parse(plannedDepartureAt) > Date.now())) {
    submitError.value = t('计划出发时间必须晚于当前时间。')
    return
  }

  const selection = buildVehicleSelections()
  if (
    selection.some(
      (item) =>
        !item.vehicleId ||
        !item.driverId ||
        !(Date.parse(item.latestReturnAt) > Date.parse(plannedDepartureAt)),
    )
  ) {
    submitError.value = t('请选择车辆和司机，并填写晚于出发时间的返仓时间。')
    return
  }

  const body = { taskIds: tasks.map((task) => task.id), plannedDepartureAt, vehicles: selection }
  const signature = JSON.stringify(body)
  if (planningSubmission?.signature !== signature) {
    planningSubmission = { signature, key: crypto.randomUUID() }
  }
  submittingPlan.value = true
  try {
    await submitPlanningJob({ ...body, requestKey: planningSubmission.key }, controller.signal)
    await router.replace({ name: 'Tasks', state: { planningSubmitted: true } })
  } catch (error) {
    if (!controller.signal.aborted) submitError.value = errorMessage(error, t('提交规划失败。'))
  } finally {
    submittingPlan.value = false
  }
}

onMounted(loadResources)
onUnmounted(() => controller.abort())
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('路线规划')">
      <template #title-start>
        <Button as-child variant="ghost" size="icon-sm">
          <RouterLink :to="{ name: 'Tasks' }" :aria-label="t('返回')">
            <ArrowLeftIcon aria-hidden="true" class="rtl:rotate-180" />
          </RouterLink>
        </Button>
      </template>
    </PageBreadcrumb>

    <FeedbackNotice v-if="!tasks.length" :message="t('请先选择配送任务。')" />

    <form v-else class="space-y-6" @submit.prevent="submit">
      <ComponentCard :title="t('规划运力')">
        <FeedbackNotice
          v-if="!canLoadResources"
          variant="destructive"
          :message="t('当前账号暂时无法读取规划运力。')"
        />
        <FeedbackNotice
          v-else-if="resourceLoadError"
          variant="destructive"
          :message="resourceLoadError"
        />
        <div class="flex flex-wrap items-end justify-between gap-3">
          <Field class="w-full sm:max-w-xs">
            <FieldLabel for="planning-departure">{{ t('计划出发时间（北京时间）') }}</FieldLabel>
            <Input
              id="planning-departure"
              v-model="departureTime"
              type="datetime-local"
              :disabled="submittingPlan"
              required
            />
          </Field>
          <div class="ms-auto flex flex-wrap justify-end gap-2">
            <Button
              type="button"
              variant="outline"
              :disabled="
                submittingPlan || vehicleRows.length >= Math.min(vehicles.length, drivers.length)
              "
              @click="vehicleRows.push(createVehicleRow())"
            >
              {{ t('添加运力') }}
            </Button>
            <Button
              type="submit"
              :disabled="
                loadingResources ||
                submittingPlan ||
                !!resourceLoadError ||
                !vehicles.length ||
                !drivers.length
              "
            >
              {{ submittingPlan ? t('正在提交…') : t('开始规划') }}
            </Button>
          </div>
        </div>

        <FeedbackNotice v-if="submitError" variant="destructive" :message="submitError" />

        <div
          v-for="row in vehicleRows"
          :key="row.id"
          class="grid items-end gap-3 sm:grid-cols-[1fr_1fr_1fr_auto]"
        >
          <Field>
            <FieldLabel :for="`planning-vehicle-${row.id}`">{{ t('车辆') }}</FieldLabel>
            <Select
              v-model="row.vehicle"
              :disabled="loadingResources || submittingPlan || !canLoadResources"
            >
              <SelectTrigger :id="`planning-vehicle-${row.id}`">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem
                  v-for="vehicle in vehicles"
                  :key="vehicle.id"
                  :value="String(vehicle.id)"
                  :disabled="
                    vehicleRows.some(
                      (other) => other.id !== row.id && other.vehicle === String(vehicle.id),
                    )
                  "
                >
                  {{ vehicle.plateNumber }}
                </SelectItem>
              </SelectContent>
            </Select>
          </Field>
          <Field>
            <FieldLabel :for="`planning-driver-${row.id}`">{{ t('司机') }}</FieldLabel>
            <Select
              v-model="row.driver"
              :disabled="loadingResources || submittingPlan || !canLoadResources"
            >
              <SelectTrigger :id="`planning-driver-${row.id}`">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem
                  v-for="driver in drivers"
                  :key="driver.id"
                  :value="String(driver.id)"
                  :disabled="
                    vehicleRows.some(
                      (other) => other.id !== row.id && other.driver === String(driver.id),
                    )
                  "
                >
                  {{ driver.name }}
                </SelectItem>
              </SelectContent>
            </Select>
          </Field>
          <Field>
            <FieldLabel :for="`planning-return-${row.id}`">{{ t('最晚返仓时间') }}</FieldLabel>
            <Input
              :id="`planning-return-${row.id}`"
              v-model="row.latestReturnAt"
              type="datetime-local"
              :disabled="submittingPlan"
              required
            />
          </Field>
          <Button
            type="button"
            variant="ghost"
            :disabled="submittingPlan || vehicleRows.length === 1"
            @click="vehicleRows = vehicleRows.filter((item) => item.id !== row.id)"
          >
            {{ t('移除') }}
          </Button>
        </div>
      </ComponentCard>

      <ComponentCard :title="t('已选任务')">
        <TaskTable :tasks="tasks" :show-warehouse="currentUser?.role === 'system_admin'" />
      </ComponentCard>
    </form>
  </AdminLayout>
</template>
