import { ApiError, jsonObject } from './apiError'

export function object(value: unknown) {
  return jsonObject(value) ?? invalid()
}

export function invalid(): never {
  throw new ApiError('protocol')
}

export function string(value: unknown): string {
  return typeof value === 'string' ? value : invalid()
}

export function boolean(value: unknown): boolean {
  return typeof value === 'boolean' ? value : invalid()
}

export function count(value: unknown): number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value >= 0 ? value : invalid()
}

export function finite(value: unknown): number {
  return typeof value === 'number' && Number.isFinite(value) ? value : invalid()
}

export function array<T>(value: unknown, parse: (item: unknown) => T): T[] {
  return Array.isArray(value) ? value.map(parse) : invalid()
}

export function choice<const T extends string>(value: unknown, allowed: readonly T[]): T {
  return allowed.find((candidate) => candidate === value) ?? invalid()
}

export function optional<T>(value: unknown, parse: (input: unknown) => T): T | undefined {
  return value === undefined ? undefined : parse(value)
}

export const uuidPattern = /^[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}$/

export function uuid(value: unknown): string {
  return typeof value === 'string' && uuidPattern.test(value) ? value.toLowerCase() : invalid()
}

export function idPath(value: string) {
  if (!uuidPattern.test(value)) throw new ApiError('http', 404)
  return value.toLowerCase()
}

export function sha256(value: unknown): string {
  return typeof value === 'string' && /^[0-9a-f]{64}$/i.test(value) ? value : invalid()
}

export function instant(value: unknown): string {
  const date = string(value)
  return /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,9})?Z$/.test(date) && Number.isFinite(Date.parse(date)) ? date : invalid()
}

export function identified<T extends { id: string }>(value: T, id: string): T {
  return value.id === id.toLowerCase() ? value : invalid()
}
