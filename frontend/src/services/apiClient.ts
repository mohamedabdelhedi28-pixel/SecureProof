import axios, { type AxiosProgressEvent } from 'axios'
import { isOnline } from '../pwa/connectivity'
import { useAuthStore } from '../store/authStore'
import { resolveApiBase } from './apiBase'
import { ApiError, normalizeApiError } from './apiError'

type ApiPath =
  | '/auth/login'
  | '/auth/me'
  | '/auth/logout'
  | '/documents'
  | `/documents/${string}`
  | '/verifications'
  | `/verifications/${string}`
  | `/distributions/${string}`
  | '/distributions'
  | `/admin/users`
  | `/admin/users/${string}`
  | '/admin/audit'
  | '/admin/audit/verify'
  | '/recipients'

interface RequestOptions {
  path: ApiPath
  method: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  status: 200 | 201 | 204
  signal: AbortSignal
  csrfToken?: string
  params?: Record<string, string>
  body?: unknown
  binary?: boolean
  onUploadProgress?: (event: AxiosProgressEvent) => void
}

const STATE_CHANGING = new Set(['POST', 'PUT', 'PATCH', 'DELETE'])
const apiBase = resolveApiBase(import.meta.env.VITE_API_BASE_URL, window.location.origin, import.meta.env.DEV)
const client = axios.create({
  adapter: 'fetch',
  timeout: 15_000,
  withCredentials: true,
  fetchOptions: { redirect: 'error', cache: 'no-store' },
  headers: { Accept: 'application/json, application/problem+json' },
})

export async function requestJson(options: RequestOptions): Promise<unknown> {
  if (!apiBase) throw new ApiError('configuration')
  if (!isOnline()) throw new ApiError('network')

  const csrf = options.csrfToken ?? (STATE_CHANGING.has(options.method) ? useAuthStore.getState().session?.csrfToken : undefined)

  try {
    const response = await client.request<unknown>({
      url: apiBase + options.path,
      method: options.method,
      signal: options.signal,
      params: options.params,
      data: options.body,
      headers: {
        'Content-Type': options.binary ? 'application/octet-stream' : options.body ? 'application/json' : undefined,
        'X-CSRF-Token': csrf,
      },
      timeout: options.binary ? 90_000 : undefined,
      onUploadProgress: options.onUploadProgress,
    })
    if (options.status !== 204) {
      const contentType = response.headers['content-type']
      if (response.status !== options.status ||
        typeof contentType !== 'string' || contentType.toLowerCase().split(';')[0].trim() !== 'application/json') {
        throw new ApiError('protocol')
      }
    }
    return response.data
  } catch (cause) {
    const error = normalizeApiError(cause)
    if (!options.signal.aborted && error.status === 401) useAuthStore.getState().expireSession()
    throw options.signal.aborted ? new ApiError('canceled') : error
  }
}
