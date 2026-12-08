import type { TargetRole } from './workspace'

export type BackendRole = TargetRole

export interface Credentials {
  email: string
  password: string
}

export interface UserDto {
  id: string
  email: string
  role: BackendRole
  enabled: boolean
  createdAt: string
}

export interface SessionResponse {
  user: UserDto
  csrfToken: string
}

export interface DocumentDto {
  id: string
  filename: string
  sha256: string
  sizeBytes: number
  uploadedAt: string
  protectedSha256?: string
}

export interface CookieSession {
  user: UserDto
  csrfToken: string
}
