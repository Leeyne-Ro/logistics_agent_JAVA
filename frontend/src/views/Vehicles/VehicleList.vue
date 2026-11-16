<script setup lang="ts">
import { t } from '@/i18n'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { errorMessage } from '@/api/client'
import { currentUser } from '@/api/session'
import { listVehicles } from '@/api/vehicles'
import { listAllWarehouses, type Warehouse } from '@/api/warehouses'
import ManagementList from '@/components/common/ManagementList.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { TableCell } from '@/components/ui/table'
import VehicleDialog from '@/components/vehicles/VehicleDialog.vue'

const columns = ['车辆编号', '车牌号', '所属仓库', '最大载重', '最大容积', '状态', '操作']
const systemAdmin = computed(() => currentUser.value?.role === 'system_admin')
const warehouses = ref<Warehouse[]>([])
const warehouseLoading = ref(false)
const warehouseError = ref('')
const controller = new AbortController()

async function loadWarehouses() {
  if (!systemAdmin.value || warehouseLoading.value) return
  warehouseLoading.value = true
  warehouseError.value = ''
  try {
    warehouses.value = await listAllWarehouses(controller.signal)
  } catch (error) {
    if (!controller.signal.aborted)
      warehouseError.value = errorMessage(error, t('无法加载仓库选项。'))
  } finally {
    warehouseLoading.value = false
  }
}

onMounted(loadWarehouses)
onUnmounted(() => controller.abort())
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('车辆管理')" />
    <ManagementList
      :label="t('车辆')"
      :keyword-label="t('车牌号')"
      :columns="columns"
      :warehouses="systemAdmin ? warehouses : undefined"
      :fetch-page="listVehicles"
    >
      <template #create="{ disabled, saved, failed }">
        <VehicleDialog
          :warehouses="warehouses"
          :disabled="disabled || (systemAdmin && !warehouses.length)"
          @saved="saved"
          @failed="failed"
        />
      </template>
      <template #warning>
        <Alert v-if="warehouseError" variant="destructive">
          <AlertDescription>{{ warehouseError }}</AlertDescription>
          <Button variant="outline" size="sm" class="mt-2 w-fit" @click="loadWarehouses">{{
            t('重试加载仓库')
          }}</Button>
        </Alert>
        <Alert v-else-if="systemAdmin && !warehouseLoading && !warehouses.length" variant="warning">
          <AlertDescription>{{ t('请先建立仓库，再新增车辆。') }}</AlertDescription>
        </Alert>
      </template>
      <template #row="{ item, disabled, saved, failed, refresh }">
        <TableCell class="px-4 py-3 whitespace-nowrap">{{ item.displayCode }}</TableCell>
        <TableCell class="px-4 py-3 font-medium whitespace-nowrap">{{
          item.plateNumber
        }}</TableCell>
        <TableCell class="min-w-32 px-4 py-3 wrap-break-word">{{
          item.warehouseName || '—'
        }}</TableCell>
        <TableCell class="px-4 py-3 whitespace-nowrap">{{ item.capacityWeightKg }} kg</TableCell>
        <TableCell class="px-4 py-3 whitespace-nowrap">{{ item.capacityVolumeM3 }} m³</TableCell>
        <TableCell class="px-4 py-3">
          <Badge :color="item.enabled ? 'success' : 'gray'" size="sm">{{
            item.enabled ? t('已启用') : t('已停用')
          }}</Badge>
        </TableCell>
        <TableCell class="px-4 py-3">
          <VehicleDialog
            :vehicle="item"
            :disabled="disabled"
            @saved="saved"
            @failed="failed"
            @refresh="refresh"
          />
        </TableCell>
      </template>
    </ManagementList>
  </AdminLayout>
</template>
