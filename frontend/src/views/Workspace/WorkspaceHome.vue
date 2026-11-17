<script setup lang="ts">
import { t } from '@/i18n'
import ComponentCard from '@/components/common/ComponentCard.vue'
import PageBreadcrumb from '@/components/common/PageBreadcrumb.vue'
import AdminLayout from '@/components/layout/AdminLayout.vue'
</script>

<template>
  <AdminLayout>
    <PageBreadcrumb :page-title="t('工作台')" />
    <ComponentCard :title="t('Delivery Routes')">
      <p class="text-sm text-gray-600 dark:text-gray-400">
        {{ t('仓库、门店、车辆和配送任务将从这里进入。') }}
      </p>
    </ComponentCard>
  </AdminLayout>
</template>
