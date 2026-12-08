import type { Role } from '../types/workspace'
import { requestJson, requestPdf } from './apiClient'
import { ApiError } from './apiError'
import { parseUser } from './authApi'
import { array, boolean, choice, count, finite, identified, idPath, instant, invalid, object, optional, sha256, string, uuid } from './contract'
import { validatePdf } from '../utils/pdf'

const verdicts = ['INTACT', 'MODIFIED', 'UNKNOWN_ID', 'NOT_EXTRACTABLE'] as const
const confidenceLevels = ['CONFIRMED', 'PROBABLE', 'INCONCLUSIVE'] as const

export const verdictLabels = {
  INTACT: 'Intègre', MODIFIED: 'Modifié', UNKNOWN_ID: 'Identifiant inconnu', NOT_EXTRACTABLE: 'Non extractible',
}
export const confidenceLabels = { CONFIRMED: 'Confirmé', PROBABLE: 'Probable', INCONCLUSIVE: 'Non concluant' }

function verdict(value: unknown) { return choice(value, verdicts) }

async function validateUpload(file: File, signal: AbortSignal) {
  const error = await validatePdf(file)
  if (signal.aborted) throw new ApiError('canceled')
  if (error) throw new ApiError('http', 400)
}

export function downloadProtected(id: string, signal: AbortSignal) {
  return requestPdf(`/documents/${idPath(id)}/protected`, signal)
}

export async function deleteDocument(id: string, signal: AbortSignal) {
  await requestJson({ path: `/documents/${idPath(id)}`, method: 'DELETE', status: 204, signal })
}

function verificationRecord(value: unknown) {
  const row = object(value)
  return { id: uuid(row.id), status: verdict(row.status), submittedSha256: sha256(row.submittedSha256), verifiedAt: instant(row.verifiedAt) }
}

export async function verificationHistory(id: string, signal: AbortSignal) {
  return array(await requestJson({ path: `/documents/${idPath(id)}/verifications`, method: 'GET', status: 200, signal }), (value) => {
    const row = object(value)
    return { ...verificationRecord(row), performedBy: uuid(row.performedBy), distributionId: row.distributionId === '' ? undefined : uuid(row.distributionId) }
  })
}

export async function verifyPdf(file: File, signal: AbortSignal) {
  await validateUpload(file, signal)
  const row = object(await requestJson({ path: '/verifications', method: 'POST', status: 200, body: file, binary: true, signal }))
  return {
    ...verificationRecord(row),
    techniquesFound: array(row.techniquesFound, string),
    referenceIntegrity: boolean(row.referenceIntegrity),
    document: optional(row.document, (value) => {
      const document = object(value)
      return { id: uuid(document.id), filename: string(document.filename), uploadedAt: instant(document.uploadedAt) }
    }),
    distribution: optional(row.distribution, (value) => {
      const item = object(value)
      return { id: uuid(item.id), recipientId: uuid(item.recipientId), distributedAt: instant(item.distributedAt), active: boolean(item.active) }
    }),
  }
}

function parseDistribution(value: unknown) {
  const row = object(value)
  return {
    id: uuid(row.id), documentId: uuid(row.documentId), recipientId: uuid(row.recipientId), recipientEmail: string(row.recipientEmail),
    distributedAt: instant(row.distributedAt), active: boolean(row.active), revokedAt: optional(row.revokedAt, instant),
    copySha256: sha256(row.copySha256), downloads: count(row.downloads), referenceIntegrity: boolean(row.referenceIntegrity),
    fingerprintId: optional(row.fingerprintId, string),
  }
}
export type DistributionEntry = ReturnType<typeof parseDistribution>

export async function listRecipients(signal: AbortSignal) {
  return array(await requestJson({ path: '/recipients', method: 'GET', status: 200, signal }), (value) => {
    const row = object(value)
    return { id: uuid(row.id), email: string(row.email) }
  })
}

export async function distributionsFor(id: string, signal: AbortSignal) {
  const documentId = idPath(id)
  return array(await requestJson({ path: `/documents/${documentId}/distributions`, method: 'GET', status: 200, signal }), (value) => {
    const row = parseDistribution(value)
    return row.documentId === documentId ? row : invalid()
  })
}

export async function createDistribution(id: string, recipients: string[], signal: AbortSignal) {
  const documentId = idPath(id)
  const recipientIds = recipients.map(idPath)
  const rows = array(await requestJson({
    path: `/documents/${documentId}/distributions`, method: 'POST', status: 201, body: { recipientIds }, processing: true, signal,
  }), parseDistribution)
  if (rows.length !== recipientIds.length || new Set(rows.map((row) => row.recipientId)).size !== recipientIds.length ||
      rows.some((row) => row.documentId !== documentId || !recipientIds.includes(row.recipientId))) return invalid()
  return rows
}

export async function revokeDistribution(id: string, signal: AbortSignal) {
  await requestJson({ path: `/distributions/${idPath(id)}/revoke`, method: 'POST', status: 204, signal })
}

export async function listCopies(signal: AbortSignal) {
  return array(await requestJson({ path: '/distributions', method: 'GET', status: 200, signal }), (value) => {
    const row = object(value)
    return {
      id: uuid(row.id), documentId: uuid(row.documentId), filename: string(row.filename),
      distributedAt: instant(row.distributedAt), active: boolean(row.active), revokedAt: optional(row.revokedAt, instant),
    }
  })
}
export type CopyEntry = Awaited<ReturnType<typeof listCopies>>[number]

export function downloadCopy(id: string, signal: AbortSignal) {
  return requestPdf(`/distributions/${idPath(id)}/copy`, signal)
}

function parseAnalysis(value: unknown) {
  const row = object(value)
  return {
    id: uuid(row.id), analyzedAt: instant(row.analyzedAt), performedBy: uuid(row.performedBy),
    submittedSha256: sha256(row.submittedSha256), reportSha256: sha256(row.reportSha256),
    integrityStatus: verdict(row.integrityStatus), confidence: choice(row.confidence, confidenceLevels),
    recordIntegrity: boolean(row.recordIntegrity), documentId: optional(row.documentId, uuid),
    distributionId: optional(row.distributionId, uuid),
  }
}
export type AnalysisEntry = ReturnType<typeof parseAnalysis>

export async function listAnalyses(signal: AbortSignal) {
  return array(await requestJson({ path: '/analyses', method: 'GET', status: 200, signal }), parseAnalysis)
}

export async function getAnalysis(id: string, signal: AbortSignal) {
  return identified(parseAnalysis(await requestJson({ path: `/analyses/${idPath(id)}`, method: 'GET', status: 200, signal })), id)
}

export function downloadReport(id: string, signal: AbortSignal) {
  return requestPdf(`/analyses/${idPath(id)}/report`, signal)
}

export async function analysePdf(file: File, documentId: string, signal: AbortSignal) {
  await validateUpload(file, signal)
  const row = object(await requestJson({
    path: '/analyses', method: 'POST', status: 201, binary: true, signal, body: file, processing: true,
    params: documentId ? { documentId: idPath(documentId) } : undefined,
  }))
  return {
    ...parseAnalysis(row),
    candidatesExamined: count(row.candidatesExamined), truncated: boolean(row.truncated),
    techniquesFound: array(row.techniquesFound, string), reasons: array(row.reasons, string),
    suspects: array(row.suspects, (value) => {
      const suspect = object(value)
      return {
        id: uuid(suspect.distributionId), documentId: uuid(suspect.documentId), recipientId: uuid(suspect.recipientId),
        recipientEmail: string(suspect.recipientEmail), fingerprintId: string(suspect.fingerprintId),
        watermarkDetected: boolean(suspect.watermarkDetected), watermarkScore: finite(suspect.watermarkScore),
        fingerprintDetected: boolean(suspect.fingerprintDetected), fingerprintBits: count(suspect.fingerprintBits),
        exactCopy: boolean(suspect.exactCopy), referenceIntegrity: boolean(suspect.referenceIntegrity),
      }
    }),
  }
}

export async function listUsers(signal: AbortSignal) {
  return array(await requestJson({ path: '/admin/users', method: 'GET', status: 200, signal }), parseUser)
}

export async function createUser(body: { email: string; password: string; role: Role }, signal: AbortSignal) {
  return parseUser(await requestJson({ path: '/admin/users', method: 'POST', status: 201, signal, body }))
}

export async function changeUserRole(id: string, role: Role, signal: AbortSignal) {
  return identified(parseUser(await requestJson({
    path: `/admin/users/${idPath(id)}/role`, method: 'PATCH', status: 200, body: { role }, signal,
  })), id)
}

export async function changeUserStatus(id: string, enabled: boolean, signal: AbortSignal) {
  return identified(parseUser(await requestJson({
    path: `/admin/users/${idPath(id)}/status`, method: 'PATCH', status: 200, body: { enabled }, signal,
  })), id)
}

export const auditTypes = [
  'LOGIN_SUCCESS', 'LOGIN_FAILURE', 'ACCOUNT_LOCKED', 'LOGOUT', 'SECURITY_ALERT', 'REGISTER_SUCCESS',
  'USER_CREATED', 'USER_ROLE_CHANGED', 'USER_STATUS_CHANGED', 'DOCUMENT_UPLOAD', 'DOCUMENT_DOWNLOAD',
  'DOCUMENT_VERIFY_SUCCESS', 'DOCUMENT_VERIFY_FAILURE', 'DOCUMENT_DELETE', 'DISTRIBUTION_CREATED',
  'DISTRIBUTION_REVOKED', 'DISTRIBUTION_DOWNLOAD', 'ANALYSIS_PERFORMED', 'ANALYSIS_REPORT_DOWNLOAD',
  'ACCESS_DENIED', 'CSRF_REJECTED', 'RATE_LIMITED', 'PRIVILEGE_ESCALATION_ATTEMPT', 'AUDIT_CHAIN_VERIFIED',
] as const

function parseAuditEntry(value: unknown) {
  const row = object(value)
  return {
    id: String(count(row.sequence)), type: string(row.type), actor: string(row.actor), outcome: string(row.outcome),
    requestId: string(row.requestId), sourceIp: string(row.sourceIp), detail: string(row.detail),
    timestamp: instant(row.timestamp), hmac: sha256(row.hmac),
  }
}
export type AuditEntry = ReturnType<typeof parseAuditEntry>

export async function listAudit(params: Record<string, string>, signal: AbortSignal) {
  const body = object(await requestJson({ path: '/admin/audit', method: 'GET', status: 200, params, signal }))
  return { total: count(body.total), entries: array(body.entries, parseAuditEntry) }
}

export async function verifyAudit(signal: AbortSignal) {
  const row = object(await requestJson({ path: '/admin/audit/verify', method: 'GET', status: 200, signal }))
  return { valid: boolean(row.valid), headSequence: count(row.headSequence), headHmac: sha256(row.headHmac) }
}

export async function dashboard(role: Role, signal: AbortSignal) {
  const row = object(await requestJson({ path: '/dashboard', method: 'GET', status: 200, signal }))
  if (row.role !== role) throw new ApiError('protocol')
  return Object.fromEntries(Object.entries(object(row.indicators)).map(([key, value]) => [key, count(value)]))
}
