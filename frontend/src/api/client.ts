import { locale } from '@/i18n'

interface ProblemDetail {
  detail?: string
  errorCode?: string
}

interface CsrfToken {
  headerName: string
  token: string
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  signal?: AbortSignal
  acceptedStatus?: number
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string | undefined,
    detail: string,
  ) {
    super(detail)
  }
}

export function errorMessage(error: unknown, fallback: string) {
  return error instanceof ApiError && error.message ? error.message : fallback
}

export async function apiRequest<T>(
  path: string,
  { method = 'GET', body, signal, acceptedStatus }: RequestOptions = {},
): Promise<T> {
  const headers = new Headers({ Accept: 'application/json', 'Accept-Language': locale.value })
  if (method !== 'GET') {
    // Spring Security replaces the CSRF token after authentication.
    const csrf = await apiRequest<CsrfToken>('/auth/csrf', { signal })
    headers.set(csrf.headerName, csrf.token)
  }
  const multipart = body instanceof FormData
  if (body !== undefined && !multipart) headers.set('Content-Type', 'application/json')

  const response = await fetch(`/api/v1${path}`, {
    method,
    credentials: 'same-origin',
    headers,
    body: multipart ? body : body === undefined ? undefined : JSON.stringify(body),
    signal,
  })

  if (!response.ok && response.status !== acceptedStatus) {
    const problem: ProblemDetail | null = await response.json().catch(() => null)
    throw new ApiError(response.status, problem?.errorCode, problem?.detail ?? '')
  }

  if (response.status === 204) return undefined as T
  return response.json()
}
