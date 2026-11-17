<script setup lang="ts">
import {computed, onMounted, onUnmounted, ref} from 'vue'
import {useRouter} from 'vue-router'
import {errorMessage} from '@/api/client'
import {currentUser} from '@/api/session'
import {listUsers, type ManagedUser} from '@/api/users'
import {listVehicles, type Vehicle} from '@/api/vehicles'
import {submitPlanningJob, type PlanningVehicleSelection} from '@/api/planningJobs'
import type {DeliveryTask} from '@/api/tasks'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import TaskTable from '@/components/tasks/TaskTable.vue'
import {Alert, AlertDescription} from '@/components/ui/alert'
import {Button} from '@/components/ui/button'
import {Field, FieldLabel} from '@/components/ui/field'
import {Input} from '@/components/ui/input'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import {t} from '@/i18n'
import {ArrowLeftIcon} from '@/icons/layout'

const router = useRouter()
const controller = new AbortController()
const savedSelection = window.history.state?.planningSelection as
  { accountId: number; tasks: DeliveryTask[] } | undefined
const tasks =
  savedSelection?.accountId === currentUser.value?.id ? (savedSelection?.tasks ?? []) : []
const warehouseId = tasks[0]?.warehouseId
const departure = ref(tasks[0] ? `${tasks[0].businessDate}T08:00` : '')
let rowId = 0

function newRow() {
  return {id: ++rowId, vehicle: '', driver: '', latestReturnAt: ''}
}

const rows = ref([newRow()])
const vehicles = ref<Vehicle[]>([])
const drivers = ref<ManagedUser[]>([])
const loading = ref(false)
const saving = ref(false)
const loadError = ref('')
const submitError = ref('')
let lastRequest: { signature: string; key: string } | undefined

const canLoadResources = computed(() => currentUser.value?.role !== 'dispatcher')

async function loadOptions<T>(
  fetchPage: (page: number) => Promise<{ records: T[]; totalPages: number }>,
) {
  const records: T[] = []
  for (let page = 1; ; page++) {
    const result = await fetchPage(page)
    records.push(...result.records)
    if (page >= result.totalPages || !result.records.length) return records
  }
}

async function loadResources() {
  if (!warehouseId || !canLoadResources.value || loading.value) return
  loading.value = true
  loadError.value = ''
  try {
    const [availableVehicles, availableDrivers] = await Promise.all([
      loadOptions((page) =>
        listVehicles({page, keyword: '', enabled: true, warehouseId}, controller.signal),
      ),
      loadOptions((page) =>
        listUsers(
          {page, keyword: '', enabled: true, role: 'driver', warehouseId},
          controller.signal,
        ),
      ),
    ])
    vehicles.value = availableVehicles
    drivers.value = availableDrivers
  } catch (error) {
    if (!controller.signal.aborted) loadError.value = errorMessage(error, t('无法加载规划运力。'))
  } finally {
    loading.value = false
  }
}

function shanghaiDateTime(value: string) {
  return `${value}:00+08:00`
}

function selectedResources(): PlanningVehicleSelection[] {
  return rows.value.map((row) => ({
    vehicleId: Number(row.vehicle),
    driverId: Number(row.driver),
    latestReturnAt: shanghaiDateTime(row.latestReturnAt),
  }))
}

async function submit() {
  if (saving.value || loading.value || loadError.value || !tasks.length || !canLoadResources.value)
    return
  submitError.value = ''
  const plannedDepartureAt = shanghaiDateTime(departure.value)
  if (!(Date.parse(plannedDepartureAt) > Date.now())) {
    submitError.value = t('计划出发时间必须晚于当前时间。')
    return
  }

  const selection = selectedResources()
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

  const body = {taskIds: tasks.map((task) => task.id), plannedDepartureAt, vehicles: selection}
  const signature = JSON.stringify(body)
  if (lastRequest?.signature !== signature) {
    lastRequest = {signature, key: crypto.randomUUID()}
  }
  saving.value = true
  try {
    await submitPlanningJob({...body, requestKey: lastRequest.key}, controller.signal)
    await router.replace({name: 'Tasks', state: {planningSubmitted: true}})
  } catch (error) {
    if (!controller.signal.aborted) submitError.value = errorMessage(error, t('提交规划失败。'))
  } finally {
    saving.value = false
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
            <ArrowLeftIcon aria-hidden="true" class="rtl:rotate-180"/>
          </RouterLink>
        </Button>
      </template>
    </PageBreadcrumb>

    <Alert v-if="!tasks.length">
      <AlertDescription>{{ t('请先选择配送任务。') }}</AlertDescription>
    </Alert>

    <form v-else class="space-y-6" @submit.prevent="submit">
      <ComponentCard :title="t('规划运力')">
        <Alert v-if="!canLoadResources" variant="destructive">
          <AlertDescription>{{ t('当前账号暂时无法读取规划运力。') }}</AlertDescription>
        </Alert>
        <Alert v-else-if="loadError" variant="destructive">
          <AlertDescription>{{ loadError }}</AlertDescription>
          <Button type="button" variant="outline" size="sm" @click="loadResources">{{
              t('重试')
            }}
          </Button>
        </Alert>
        <div class="flex flex-wrap items-end justify-between gap-3">
          <Field class="w-full sm:max-w-xs">
            <FieldLabel for="planning-departure">{{ t('计划出发时间（北京时间）') }}</FieldLabel>
            <Input
              id="planning-departure"
              v-model="departure"
              type="datetime-local"
              :disabled="saving"
              required
            />
          </Field>
          <div class="ms-auto flex flex-wrap justify-end gap-2">
            <Button
              type="button"
              variant="outline"
              :disabled="saving || rows.length >= Math.min(vehicles.length, drivers.length)"
              @click="rows.push(newRow())"
            >
              {{ t('添加运力') }}
            </Button>
            <Button
              type="submit"
              :disabled="loading || saving || !!loadError || !vehicles.length || !drivers.length"
            >
              {{ saving ? t('正在提交…') : t('开始规划') }}
            </Button>
          </div>
        </div>

        <Alert v-if="submitError" variant="destructive">
          <AlertDescription>{{ submitError }}</AlertDescription>
        </Alert>

        <div
          v-for="row in rows"
          :key="row.id"
          class="grid items-end gap-3 sm:grid-cols-[1fr_1fr_1fr_auto]"
        >
          <Field>
            <FieldLabel :for="`planning-vehicle-${row.id}`">{{ t('车辆') }}</FieldLabel>
            <Select v-model="row.vehicle" :disabled="loading || saving || !canLoadResources">
              <SelectTrigger :id="`planning-vehicle-${row.id}`">
                <SelectValue/>
              </SelectTrigger>
              <SelectContent>
                <SelectItem
                  v-for="vehicle in vehicles"
                  :key="vehicle.id"
                  :value="String(vehicle.id)"
                  :disabled="
                    rows.some(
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
            <Select v-model="row.driver" :disabled="loading || saving || !canLoadResources">
              <SelectTrigger :id="`planning-driver-${row.id}`">
                <SelectValue/>
              </SelectTrigger>
              <SelectContent>
                <SelectItem
                  v-for="driver in drivers"
                  :key="driver.id"
                  :value="String(driver.id)"
                  :disabled="
                    rows.some((other) => other.id !== row.id && other.driver === String(driver.id))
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
              :disabled="saving"
              required
            />
          </Field>
          <Button
            type="button"
            variant="ghost"
            :disabled="saving || rows.length === 1"
            @click="rows = rows.filter((item) => item.id !== row.id)"
          >
            {{ t('移除') }}
          </Button>
        </div>
      </ComponentCard>

      <ComponentCard :title="t('已选任务')">
        <TaskTable :tasks="tasks" :show-warehouse="currentUser?.role === 'system_admin'"/>
      </ComponentCard>
    </form>
  </AdminLayout>
</template>
