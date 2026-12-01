<script setup lang="ts">
import EmptyTableRow from '@/components/common/EmptyTableRow.vue'
import { taskStatuses, type DeliveryTask } from '@/api/tasks'
import { Badge } from '@/components/ui/badge'
import {
  listTableClasses,
  Table,
  TableBody,
  TableCell,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import { t } from '@/i18n'
import { formatReceiveTime, formatServiceDuration } from '@/utils/taskTime'

defineProps<{
  tasks: DeliveryTask[]
  showWarehouse?: boolean
  loading?: boolean
  selectedIds?: ReadonlySet<number>
}>()
</script>

<template>
  <div :class="listTableClasses.container" :aria-busy="loading">
    <Table :class="listTableClasses.table">
      <TableHeader :class="listTableClasses.header">
        <TableRow class="whitespace-nowrap">
          <TableCell
            v-if="$slots['selection-header']"
            is-header
            scope="col"
            :class="listTableClasses.cell"
          >
            <slot name="selection-header" />
          </TableCell>
          <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
            t('任务编号')
          }}</TableCell>
          <TableCell
            v-if="showWarehouse"
            is-header
            scope="col"
            :class="listTableClasses.headerCell"
            >{{ t('发出仓库') }}</TableCell
          >
          <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
            t('配送日期')
          }}</TableCell>
          <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
            t('收货门店')
          }}</TableCell>
          <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
            t('重量 / 体积')
          }}</TableCell>
          <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
            t('收货时间段')
          }}</TableCell>
          <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
            t('服务时长')
          }}</TableCell>
          <TableCell is-header scope="col" :class="listTableClasses.headerCell">{{
            t('状态')
          }}</TableCell>
          <TableCell
            v-if="$slots.reason"
            is-header
            scope="col"
            :class="listTableClasses.headerCell"
            >{{ t('未安排原因') }}</TableCell
          >
          <TableCell
            v-if="$slots.actions"
            is-header
            scope="col"
            :class="listTableClasses.headerCell"
            >{{ t('操作') }}</TableCell
          >
        </TableRow>
      </TableHeader>
      <TableBody :class="listTableClasses.body">
        <EmptyTableRow
          v-if="!tasks.length"
          :loading="loading"
          :colspan="
            7 +
            (showWarehouse ? 1 : 0) +
            ($slots['selection-header'] ? 1 : 0) +
            ($slots.reason ? 1 : 0) +
            ($slots.actions ? 1 : 0)
          "
        />
        <TableRow
          v-for="task in tasks"
          :key="task.id"
          :class="{ 'bg-brand-25 dark:bg-brand-500/10': selectedIds?.has(task.id) }"
        >
          <TableCell v-if="$slots.selection" :class="listTableClasses.cell">
            <slot name="selection" :task="task" />
          </TableCell>
          <TableCell :class="listTableClasses.cell" class="font-medium whitespace-nowrap">{{
            task.displayCode
          }}</TableCell>
          <TableCell v-if="showWarehouse" :class="listTableClasses.cell">{{
            task.warehouseName || '—'
          }}</TableCell>
          <TableCell :class="listTableClasses.cell" class="whitespace-nowrap">{{
            task.businessDate
          }}</TableCell>
          <TableCell :class="listTableClasses.cell">
            <span class="block max-w-48 truncate" :title="task.storeNameSnapshot">
              {{ task.storeNameSnapshot }}
            </span>
          </TableCell>
          <TableCell :class="listTableClasses.cell" class="whitespace-nowrap"
            >{{ task.weightKg }} kg / {{ task.volumeM3 }} m³</TableCell
          >
          <TableCell :class="listTableClasses.cell" class="whitespace-nowrap">
            {{ formatReceiveTime(task.receiveWindowStart) }}–{{
              formatReceiveTime(task.receiveWindowEnd)
            }}
          </TableCell>
          <TableCell :class="listTableClasses.cell" class="whitespace-nowrap">{{
            formatServiceDuration(task.serviceDurationSeconds)
          }}</TableCell>
          <TableCell :class="listTableClasses.cell">
            <Badge :color="taskStatuses[task.status].color" size="sm">{{
              t(taskStatuses[task.status].label)
            }}</Badge>
          </TableCell>
          <TableCell v-if="$slots.reason" :class="listTableClasses.cell">
            <slot name="reason" :task="task" />
          </TableCell>
          <TableCell v-if="$slots.actions" :class="listTableClasses.cell">
            <slot name="actions" :task="task" />
          </TableCell>
        </TableRow>
      </TableBody>
    </Table>
  </div>
</template>
