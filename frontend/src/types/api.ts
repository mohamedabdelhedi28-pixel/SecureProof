import type { Identity } from './workspace'

export type BackendRole = 'ADMIN' | 'SUBMITTER' | 'VERIFIER'

export interface Credentials {
  email: string
  password: string
}

export interface TokenResponse {
  token: string
}

export interface DocumentDto {
  id: string
  filename: string
  sha256: string
  sizeBytes: number
  uploadedAt: string
}

export interface BearerSession {
  token: string
  identity: Identity & { role: BackendRole }
  issuedAt: number
  expiresAt: number
  id: string
}
