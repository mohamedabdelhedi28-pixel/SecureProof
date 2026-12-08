import type { BearerSession, Credentials, TokenResponse } from '../types/api'
import { ApiError, jsonObject } from './apiError'
import { requestJson } from './apiClient'

function readToken(response: TokenResponse): BearerSession {
  const match = /^v4\.public\.([A-Za-z0-9_-]+)$/.exec(response.token)
  if (!match) throw new ApiError('protocol')

  let claims: Record<string, unknown> | null
  try {
    // The last 64 bytes are the Ed25519 signature. The frontend reads only the claims for UX.
    const decoded = atob(match[1].replace(/-/g, '+').replace(/_/g, '/'))
    if (decoded.length <= 64) throw new Error()
    const payload = Uint8Array.from(decoded.slice(0, -64), (character) => character.charCodeAt(0))
    claims = jsonObject(JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(payload)))
  } catch {
    throw new ApiError('protocol')
  }

  if (!claims) throw new ApiError('protocol')
  const { role, sub, email, iat, exp, jti } = claims
  if ((role !== 'ADMIN' && role !== 'SUBMITTER' && role !== 'VERIFIER') ||
    typeof sub !== 'string' || !sub.trim() || typeof email !== 'string' || !email.trim() ||
    typeof jti !== 'string' || !jti.trim() || typeof iat !== 'number' || !Number.isInteger(iat) ||
    !Number.isSafeInteger(iat * 1000) || iat < 0 ||
    typeof exp !== 'number' || !Number.isSafeInteger(exp * 1000) || !Number.isInteger(exp) ||
    exp <= iat || exp * 1000 <= Date.now()) {
    throw new ApiError('protocol')
  }
  return { token: response.token, issuedAt: iat * 1000, expiresAt: exp * 1000, id: jti, identity: { role, email, name: email } }
}

export async function authenticate(credentials: Credentials, register: boolean, signal: AbortSignal): Promise<BearerSession> {
  const data = await requestJson({
    path: register ? '/auth/register' : '/auth/login',
    method: 'POST',
    status: register ? 201 : 200,
    body: credentials,
    signal,
  })
  const response = jsonObject(data)
  if (typeof response?.token !== 'string') throw new ApiError('protocol')
  const session = readToken({ token: response.token })
  if (register && session.identity.role !== 'SUBMITTER') throw new ApiError('protocol')
  return session
}
