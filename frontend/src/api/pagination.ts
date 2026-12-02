export interface PageResponse<T> {
  records: T[]
  total: number
  page: number
  size: number
  totalPages: number
}

export async function fetchAllPages<T>(
  fetchPage: (page: number) => Promise<Pick<PageResponse<T>, 'records' | 'totalPages'>>,
): Promise<T[]> {
  const records: T[] = []

  for (let page = 1; ; page++) {
    const result = await fetchPage(page)
    records.push(...result.records)
    if (page >= result.totalPages || result.records.length === 0) return records
  }
}
