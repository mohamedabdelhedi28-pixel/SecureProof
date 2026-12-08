import type { DocumentDto } from '../types/api'
import type { DocumentRecord } from '../types/workspace'
import { maxPdfBytes, validatePdf } from '../utils/pdf'
import { ApiError, jsonObject } from './apiError'
import { requestJson } from './apiClient'
import { array, boolean, optional, string } from './contract'

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const hash = /^[0-9a-f]{64}$/i
const instant = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?Z$/

function parseDocument(value: unknown): DocumentDto {
  const data = jsonObject(value)
  if (!data) throw new ApiError('protocol')
  const { id, filename, sha256, sizeBytes, uploadedAt, protectedSha256 } = data
  if (typeof id !== 'string' || !uuid.test(id) || typeof filename !== 'string' ||
    typeof sha256 !== 'string' || !hash.test(sha256) ||
    typeof sizeBytes !== 'number' || !Number.isSafeInteger(sizeBytes) || sizeBytes <= 5 || sizeBytes > maxPdfBytes ||
    typeof uploadedAt !== 'string' || !instant.test(uploadedAt) || !Number.isFinite(Date.parse(uploadedAt))) {
    throw new ApiError('protocol')
  }
  if (protectedSha256 !== undefined && (typeof protectedSha256 !== 'string' || !hash.test(protectedSha256))) {
    throw new ApiError('protocol')
  }
  const protectedStatus = boolean(data.protected)
  const techniques = optional(data.techniques, (value) => array(value, string))
  if (protectedStatus !== !!protectedSha256 || protectedStatus !== !!techniques?.length) throw new ApiError('protocol')
  return { id, filename, sha256, sizeBytes, uploadedAt, protected: protectedStatus, protectedSha256, techniques }
}

function toRecord(dto: DocumentDto): DocumentRecord {
  return { id: dto.id, name: dto.filename, originalHash: dto.sha256, size: dto.sizeBytes, date: dto.uploadedAt,
    status: dto.protected ? 'protected' : 'registered', protectedHash: dto.protectedSha256, techniques: dto.techniques }
}

export async function listDocuments(signal: AbortSignal): Promise<DocumentRecord[]> {
  const data = await requestJson({ path: '/documents', method: 'GET', status: 200, signal })
  if (!Array.isArray(data)) throw new ApiError('protocol')
  const documents = data.map((document) => toRecord(parseDocument(document)))
  if (new Set(documents.map(({ id }) => id)).size !== documents.length) throw new ApiError('protocol')
  return documents
}

export async function getDocument(id: string, signal: AbortSignal): Promise<DocumentRecord> {
  if (!uuid.test(id)) throw new ApiError('http', 404)
  const data = await requestJson({
    path: `/documents/${encodeURIComponent(id)}`, method: 'GET', status: 200, signal,
  })
  const document = parseDocument(data)
  if (document.id.toLowerCase() !== id.toLowerCase()) throw new ApiError('protocol')
  return toRecord(document)
}

export async function uploadDocument(file: File, signal: AbortSignal, onProgress: (progress: number) => void): Promise<DocumentRecord> {
  if (file.size > maxPdfBytes) throw new ApiError('http', 413)
  const invalid = await validatePdf(file)
  if (signal.aborted) throw new ApiError('canceled')
  if (invalid) throw new ApiError('http', 400)
  const data = await requestJson({
    path: '/documents',
    method: 'POST',
    status: 201,
    signal,
    body: file,
    binary: true,
    params: { filename: file.name },
    // Fetch streaming uploads require a compatible browser and HTTP/2+ endpoint.
    onUploadProgress: import.meta.env.VITE_API_STREAM_UPLOAD === 'true'
      ? ({ loaded }) => onProgress(Math.min(100, Math.floor(loaded / file.size * 100)))
      : undefined,
  })
  const uploaded = parseDocument(data)
  if (!uploaded.protected) throw new ApiError('protocol')
  return toRecord(uploaded)
}
