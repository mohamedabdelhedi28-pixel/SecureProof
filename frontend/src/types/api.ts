import type { Role } from './workspace'

export interface Credentials {
  email: string
  password: string
}

export interface UserDto {
  id: string
  email: string
  role: Role
  enabled: boolean
  createdAt: string
}

export interface DocumentDto {
  id: string
  filename: string
  sha256: string
  sizeBytes: number
  uploadedAt: string
  protected: boolean
  protectedSha256?: string
  techniques?: string[]
}

export interface CookieSession {
  user: UserDto
  csrfToken: string
}
