import type { CookieSession, Credentials, UserDto } from '../types/api'
import { targetRoles } from '../types/workspace'
import { ApiError } from './apiError'
import { requestJson } from './apiClient'
import { boolean, choice, instant, invalid, object, string, uuid } from './contract'

export function parseUser(value: unknown): UserDto {
  const user = object(value)
  return {
    id: uuid(user.id), email: string(user.email), role: choice(user.role, targetRoles),
    enabled: boolean(user.enabled), createdAt: instant(user.createdAt),
  }
}

function parseSession(data: unknown): CookieSession {
  const response = object(data)
  const user = parseUser(response.user)
  const csrfToken = string(response.csrfToken)
  if (!user.enabled || !/^[A-Za-z0-9_-]{16,256}$/.test(csrfToken)) return invalid()
  return { user, csrfToken }
}

export async function authenticate(credentials: Credentials, signal: AbortSignal): Promise<CookieSession> {
  return parseSession(await requestJson({
    path: '/auth/login', method: 'POST', status: 200, body: credentials, signal, sessionRequest: true,
  }))
}

export async function restoreSession(signal: AbortSignal): Promise<CookieSession | null> {
  try {
    return parseSession(await requestJson({
      path: '/auth/me', method: 'GET', status: 200, signal, sessionRequest: true,
    }))
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) return null
    throw error
  }
}

export async function logout(signal: AbortSignal): Promise<void> {
  await requestJson({ path: '/auth/logout', method: 'POST', status: 204, body: {}, signal, sessionRequest: true })
}
