import type { LocationQuery } from 'vue-router'

// 返回列表时保留筛选和页码，不恢复规划历史抽屉的打开状态。
export function batchListQuery(query: LocationQuery) {
  return Object.fromEntries(
    ['page', 'warehouseId', 'businessDate', 'status'].flatMap((key) =>
      typeof query[key] === 'string' ? [[key, query[key]]] : [],
    ),
  ) as Record<string, string>
}
