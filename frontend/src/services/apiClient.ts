import axios, { type AxiosProgressEvent } from 'axios'
import { isOnline } from '../pwa/connectivity'
import { useAuthStore } from '../store/authStore'
import { resolveApiBase } from './apiBase'
import { ApiError, normalizeApiError } from './apiError'

type ApiPath = '/auth/login' | '/auth/register' | '/documents' | `/documents/${string}`

interface RequestOptions {
  path: ApiPath
  method: 'GET' | 'POST'
  status: 200 | 201
  authenticated?: boolean
  signal: AbortSignal
  params?: Record<string, string>
  body?: unknown
  binary?: boolean
  onUploadProgress?: (event: AxiosProgressEvent) => void
}

const apiBase = resolveApiBase(import.meta.env.VITE_API_BASE_URL, window.location.origin, import.meta.env.DEV)
const client = axios.create({
  adapter: 'fetch',
  timeout: 15_000,
  withCredentials: false,
  fetchOptions: { redirect: 'error', cache: 'no-store' },
  headers: { Accept: 'application/json, application/problem+json' },
})

export async function requestJson(options: RequestOptions): Promise<unknown> {
  if (!apiBase) throw new ApiError('configuration')
  if (!isOnline()) throw new ApiError('network')

  const auth = useAuthStore.getState()
  const session = options.authenticated ? auth.session : null
  if (options.authenticated && !session) throw new ApiError('canceled')
  if (session && !auth.checkSession(session.id)) throw new ApiError('canceled')

  const sources = session ? [options.signal, session.controller.signal] : []
  const controller = session ? new AbortController() : null
  const signal = controller?.signal ?? options.signal
  const cancel = () => controller?.abort()
  for (const source of sources) {
    if (source.aborted) cancel()
    else source.addEventListener('abort', cancel, { once: true })
  }
  try {
    const response = await client.request<unknown>({
      url: apiBase + options.path,
      method: options.method,
      signal,
      params: options.params,
      data: options.body,
      headers: {
        'Content-Type': options.binary ? 'application/octet-stream' : options.body ? 'application/json' : undefined,
        Authorization: session ? 'Bearer ' + session.token : undefined,
      },
      timeout: options.binary ? 90_000 : undefined,
      onUploadProgress: options.onUploadProgress,
    })
    if (signal.aborted) throw new ApiError('canceled')
    if (session && !auth.checkSession(session.id)) throw new ApiError('canceled')
    const contentType = response.headers['content-type']
    if (response.status !== options.status ||
      typeof contentType !== 'string' || contentType.toLowerCase().split(';')[0].trim() !== 'application/json') {
      throw new ApiError('protocol')
    }
    return response.data
  } catch (cause) {
    const error = normalizeApiError(cause)
    if (session && !signal.aborted && error.status === 401) auth.expireSession(session.id)
    throw signal.aborted ? new ApiError('canceled') : error
  } finally {
    for (const source of sources) source.removeEventListener('abort', cancel)
  }
}
