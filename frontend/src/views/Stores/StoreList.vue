<script setup lang="ts">
import { t } from '@/i18n'
import { listStores } from '@/api/stores'
import ManagementList from '@/components/common/ManagementList.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
import StoreDialog from '@/components/stores/StoreDialog.vue'
import { Badge } from '@/components/ui/badge'
import { TableCell } from '@/components/ui/table'

const columns = ['门店编号', '门店名称', '门店地址', '默认收货时段', '状态', '操作']
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('门店管理')" />
    <ManagementList
      :label="t('门店')"
      :keyword-label="t('门店名称')"
      :columns="columns"
      :fetch-page="listStores"
    >
      <template #create="{ disabled, saved, failed }">
        <StoreDialog :disabled="disabled" @saved="saved" @failed="failed" />
      </template>
      <template #row="{ item, disabled, saved, failed, refresh }">
        <TableCell class="px-4 py-3 whitespace-nowrap">{{ item.displayCode }}</TableCell>
        <TableCell class="min-w-32 px-4 py-3 font-medium wrap-break-word">{{
          item.name
        }}</TableCell>
        <TableCell class="min-w-56 px-4 py-3 wrap-break-word">{{ item.address }}</TableCell>
        <TableCell class="px-4 py-3 whitespace-nowrap">
          {{
            item.defaultReceiveStart && item.defaultReceiveEnd
              ? `${item.defaultReceiveStart}–${item.defaultReceiveEnd}`
              : '—'
          }}
        </TableCell>
        <TableCell class="px-4 py-3">
          <Badge :color="item.enabled ? 'success' : 'gray'" size="sm">{{
            item.enabled ? t('已启用') : t('已停用')
          }}</Badge>
        </TableCell>
        <TableCell class="px-4 py-3">
          <StoreDialog
            :store="item"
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
