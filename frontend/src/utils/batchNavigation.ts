import type { LocationQuery } from 'vue-router'

// Keep list navigation context without reopening the planning-history drawer.
export function batchListQuery(query: LocationQuery) {
  return Object.fromEntries(
    ['page', 'warehouseId', 'businessDate', 'status'].flatMap((key) =>
      typeof query[key] === 'string' ? [[key, query[key]]] : [],
    ),
  ) as Record<string, string>
}
