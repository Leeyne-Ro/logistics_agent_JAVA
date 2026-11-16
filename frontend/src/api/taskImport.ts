import { sessionRequest } from './session'

const importPath = '/tasks/import'
export const taskImportTemplateUrl = `/api/v1${importPath}/template`

interface TaskImportError {
  rowNumber: number
  field: string
  code: string
  message: string
}

interface ImportResult {
  warehouseId: number
  totalRows: number
  errors: TaskImportError[]
}

export interface TaskImportPreview extends ImportResult {
  validRows: number
  canImport: boolean
}

export interface TaskImportConfirmation extends ImportResult {
  importedRows: number
}

function importForm(file: File, warehouseId?: number) {
  const data = new FormData()
  data.set('file', file)
  if (warehouseId !== undefined) data.set('warehouseId', String(warehouseId))
  return data
}

export function previewTaskImport(
  file: File,
  warehouseId: number | undefined,
  signal: AbortSignal,
) {
  return sessionRequest<TaskImportPreview>(`${importPath}/preview`, {
    method: 'POST',
    body: importForm(file, warehouseId),
    signal,
  })
}

export function confirmTaskImport(file: File, warehouseId?: number) {
  return sessionRequest<TaskImportConfirmation>(`${importPath}/confirm`, {
    method: 'POST',
    body: importForm(file, warehouseId),
    acceptedStatus: 422,
  })
}
