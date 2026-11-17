export { default as Table } from './Table.vue'
export { default as TableBody } from './TableBody.vue'
export { default as TableCell } from './TableCell.vue'
export { default as TableHeader } from './TableHeader.vue'
export { default as TableRow } from './TableRow.vue'

export const listTableClasses = {
  container: 'overflow-x-auto rounded-xl border border-gray-200 dark:border-gray-800',
  table: 'text-start text-sm text-gray-700 dark:text-gray-300',
  header: 'border-b border-gray-200 bg-gray-50 dark:border-gray-800 dark:bg-white/5',
  body: 'divide-y divide-gray-100 dark:divide-gray-800',
  headerCell: 'px-4 py-3 text-start',
  cell: 'px-4 py-3',
} as const
