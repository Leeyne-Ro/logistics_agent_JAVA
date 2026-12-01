<script setup lang="ts">
import { TableCell, TableRow } from '@/components/ui/table'
import { t } from '@/i18n'
defineProps<{ colspan: number; loading?: boolean }>()
</script>

<template>
  <TableRow>
    <TableCell
      :colspan="colspan"
      class="px-4 py-8 text-center text-sm text-gray-500 dark:text-gray-400"
    >
      <span role="status">{{ loading ? t('正在加载…') : t('暂无数据') }}</span>
    </TableCell>
  </TableRow>
</template>
