import axios, { type AxiosProgressEvent } from 'axios'
import { isOnline } from '../pwa/connectivity'
import { useAuthStore } from '../store/authStore'
import { resolveApiBase } from './apiBase'
import { ApiError, isReauthentication, normalizeApiError } from './apiError'
import { confirmExpiredSession } from './sessionSync'

type ApiPath =
  | '/auth/login' | '/auth/me' | '/auth/logout' | '/dashboard'
  | '/documents' | `/documents/${string}` | '/verifications'
  | '/distributions' | `/distributions/${string}` | '/recipients'
  | '/analyses' | `/analyses/${string}`
  | '/admin/users' | `/admin/users/${string}` | '/admin/audit' | '/admin/audit/verify'

interface RequestOptions {
  path: ApiPath
  method: 'GET' | 'POST' | 'PATCH' | 'DELETE'
  status: 200 | 201 | 204
  signal: AbortSignal
  sessionRequest?: boolean
  params?: Record<string, string>
  body?: unknown
  binary?: boolean
  processing?: boolean
  onUploadProgress?: (event: AxiosProgressEvent) => void
}

const apiBase = resolveApiBase(import.meta.env.VITE_API_BASE_URL, window.location.origin, import.meta.env.DEV)
const client = axios.create({
  adapter: 'fetch',
  timeout: 15_000,
  withCredentials: true,
  fetchOptions: { redirect: 'error', cache: 'no-store' },
})

export async function requestJson(options: RequestOptions): Promise<unknown> {
  return request(options, false)
}

export async function requestPdf(path: ApiPath, signal: AbortSignal): Promise<Blob> {
  const data = await request({ path, method: 'GET', status: 200, signal, processing: true }, true)
  if (!(data instanceof Blob) || await data.slice(0, 5).text() !== '%PDF-') throw new ApiError('protocol')
  if (signal.aborted) throw new ApiError('canceled')
  return data
}

async function request(options: RequestOptions, pdf: boolean): Promise<unknown> {
  if (!apiBase) throw new ApiError('configuration')
  if (!isOnline()) throw new ApiError('network')

  const state = useAuthStore.getState()
  const isLogin = options.path === '/auth/login'
  const isSessionProbe = options.path === '/auth/me'
  const signal = isLogin || isSessionProbe
    ? options.signal : AbortSignal.any([options.signal, state.requests.signal])
  const csrf = options.method !== 'GET' && !isLogin ? state.session?.csrfToken : undefined
  if (!isLogin && !isSessionProbe && !state.session) throw new ApiError('http', 401)
  if (options.method !== 'GET' && !isLogin && !csrf) throw new ApiError('protocol')

  try {
    const response = await client.request<unknown>({
      url: apiBase + options.path,
      method: options.method,
      signal,
      params: options.params,
      data: options.body,
      headers: {
        Accept: pdf ? 'application/pdf, application/problem+json' : 'application/json, application/problem+json',
        'Content-Type': options.binary ? 'application/pdf' : options.body ? 'application/json' : undefined,
        'X-CSRF-Token': csrf,
      },
      timeout: options.processing ? 360_000 : options.binary ? 120_000 : undefined,
      onUploadProgress: options.onUploadProgress,
      responseType: pdf ? 'blob' : 'json',
    })
    if (signal.aborted) throw new ApiError('canceled')
    const contentType = response.headers['content-type']
    if (options.status !== response.status || (options.status !== 204 &&
      (typeof contentType !== 'string' || contentType.toLowerCase().split(';')[0].trim() !== (pdf ? 'application/pdf' : 'application/json')))) {
      throw new ApiError('protocol')
    }
    return response.data
  } catch (cause) {
    if (signal.aborted) throw new ApiError('canceled')
    if (axios.isAxiosError(cause) && cause.response?.data instanceof Blob &&
      cause.response.data.size <= 8192 &&
      String(cause.response.headers['content-type']).startsWith('application/problem+json')) {
      try { cause.response.data = JSON.parse(await cause.response.data.text()) as unknown } catch { /* classification uses HTTP status */ }
    }
    if (signal.aborted) throw new ApiError('canceled')
    const error = normalizeApiError(cause)
    if (!options.sessionRequest && error.status === 401 && !isReauthentication(error)
      && state.requests === useAuthStore.getState().requests) {
      await confirmExpiredSession(state.requests)
    }
    throw error
  }
}
