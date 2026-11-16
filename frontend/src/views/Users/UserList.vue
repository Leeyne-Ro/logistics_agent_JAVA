<script setup lang="ts">
import { t } from '@/i18n'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { errorMessage } from '@/api/client'
import { currentUser, roleLabels, type Role } from '@/api/session'
import { listUsers } from '@/api/users'
import { listAllWarehouses, type Warehouse } from '@/api/warehouses'
import ManagementList from '@/components/common/ManagementList.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { TableCell } from '@/components/ui/table'
import UserDialog from '@/components/users/UserDialog.vue'

const columns = ['用户编号', '用户名', '姓名', '手机号', '角色', '所属仓库', '状态', '操作']
const systemAdmin = computed(() => currentUser.value?.role === 'system_admin')
const roles = computed(() =>
  (Object.keys(roleLabels) as Role[]).filter(
    (role) => systemAdmin.value || role !== 'system_admin',
  ),
)
const warehouses = ref<Warehouse[]>([])
const loadingWarehouses = ref(false)
const warehouseError = ref('')
const controller = new AbortController()

async function loadWarehouses() {
  if (!systemAdmin.value || loadingWarehouses.value) return
  loadingWarehouses.value = true
  warehouseError.value = ''
  try {
    warehouses.value = await listAllWarehouses(controller.signal)
  } catch (error) {
    if (!controller.signal.aborted)
      warehouseError.value = errorMessage(error, t('无法加载仓库选项。'))
  } finally {
    loadingWarehouses.value = false
  }
}

onMounted(loadWarehouses)
onUnmounted(() => controller.abort())
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('用户管理')" />
    <ManagementList
      :label="t('用户')"
      :keyword-label="t('用户名、姓名或手机号')"
      :columns="columns"
      :warehouses="systemAdmin ? warehouses : undefined"
      :roles="roles"
      :fetch-page="listUsers"
    >
      <template #create="{ disabled, saved, failed }">
        <UserDialog
          :disabled="disabled"
          :roles="roles"
          :warehouses="warehouses"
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
      </template>
      <template #row="{ item, disabled, saved, failed, refresh }">
        <TableCell class="px-4 py-3 whitespace-nowrap">{{ item.displayCode }}</TableCell>
        <TableCell class="min-w-28 px-4 py-3 font-medium wrap-break-word">{{
          item.username
        }}</TableCell>
        <TableCell class="px-4 py-3 whitespace-nowrap">{{ item.name }}</TableCell>
        <TableCell class="px-4 py-3 whitespace-nowrap">{{ item.phone }}</TableCell>
        <TableCell class="px-4 py-3 whitespace-nowrap">{{ t(roleLabels[item.role]) }}</TableCell>
        <TableCell class="min-w-32 px-4 py-3 wrap-break-word">{{
          item.warehouseName || '—'
        }}</TableCell>
        <TableCell class="px-4 py-3">
          <Badge :color="item.enabled ? 'success' : 'gray'" size="sm">{{
            item.enabled ? t('已启用') : t('已停用')
          }}</Badge>
        </TableCell>
        <TableCell class="px-4 py-3">
          <UserDialog
            :account="item"
            :disabled="disabled"
            :roles="roles"
            @saved="saved"
            @failed="failed"
            @refresh="refresh"
          />
        </TableCell>
      </template>
    </ManagementList>
  </AdminLayout>
</template>
