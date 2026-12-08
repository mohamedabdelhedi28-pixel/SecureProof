import type { CookieSession, Credentials, SessionResponse } from '../types/api'
import { ApiError, jsonObject } from './apiError'
import { requestJson } from './apiClient'

function parseSession(data: unknown): CookieSession {
  const response = jsonObject(data) as Partial<SessionResponse>
  if (!response?.csrfToken || typeof response.csrfToken !== 'string') throw new ApiError('protocol')
  const user = response.user
  if (!user || typeof user.id !== 'string' || typeof user.email !== 'string' || typeof user.role !== 'string') {
    throw new ApiError('protocol')
  }
  return { user, csrfToken: response.csrfToken }
}

export async function authenticate(credentials: Credentials, signal: AbortSignal): Promise<CookieSession> {
  const data = await requestJson({
    path: '/auth/login',
    method: 'POST',
    status: 200,
    body: credentials,
    signal,
  })
  return parseSession(data)
}

export async function restoreSession(signal: AbortSignal): Promise<CookieSession | null> {
  try {
    const data = await requestJson({
      path: '/auth/me',
      method: 'GET',
      status: 200,
      signal,
    })
    return parseSession(data)
  } catch {
    return null
  }
}

export async function logout(csrfToken: string, signal: AbortSignal): Promise<void> {
  await requestJson({
    path: '/auth/logout',
    method: 'POST',
    status: 204,
    body: {},
    csrfToken,
    signal,
  }).catch(() => {})
}
