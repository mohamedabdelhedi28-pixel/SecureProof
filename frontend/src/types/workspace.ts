export const targetRoles = ['EMETTEUR', 'DESTINATAIRE', 'ANALYSTE', 'ADMIN'] as const

export type TargetRole = (typeof targetRoles)[number]
export type Role = TargetRole | 'SUBMITTER' | 'VERIFIER'

export const roleLabels: Record<Role, string> = {
  EMETTEUR: 'Émetteur',
  DESTINATAIRE: 'Destinataire',
  ANALYSTE: 'Analyste de sécurité',
  ADMIN: 'Administrateur',
  SUBMITTER: 'Émetteur',
  VERIFIER: 'Vérificateur',
}

export interface Identity {
  name: string
  email: string
  role: Role
}

export type DocumentStatus = 'registered' | 'protected' | 'distributed'

export interface DocumentRecord {
  id: string
  name: string
  category?: string
  date: string
  size: number
  status: DocumentStatus
  originalHash: string
  protectedHash?: string
  embeddedId?: string
}

export interface Recipient {
  id: string
  name: string
  email: string
}

export interface DistributionCopy {
  recipient: Recipient
  downloadedAt?: string
  hash: string
}

export interface Distribution {
  id: string
  documentId: string
  documentName: string
  date: string
  status: 'active' | 'revoked'
  copies: DistributionCopy[]
}

export interface AssignedCopy {
  id: string
  name: string
  sender: string
  date: string
  size: number
  hash: string
  status: 'active' | 'revoked'
}

export type IntegrityVerdict = 'intact' | 'modified' | 'unknown' | 'unextractable'
export type AttributionVerdict = 'confirmed' | 'probable' | 'inconclusive'

export interface Investigation {
  id: string
  fileName: string
  date: string
  integrity: IntegrityVerdict
  attribution: AttributionVerdict
  summary: string
  evidence: { label: string; value: string }[]
  reportHash: string
}

export interface Account {
  id: string
  name: string
  email: string
  role: TargetRole
  status: 'active' | 'inactive'
}

export interface AuditEvent {
  id: string
  date: string
  actor: string
  action: string
  resource: string
  result: 'success' | 'denied'
  ip: string
  requestId: string
}

export interface WorkspaceData {
  documents: DocumentRecord[]
  recipients: Recipient[]
  distributions: Distribution[]
  copies: AssignedCopy[]
  investigations: Investigation[]
  accounts: Account[]
  audit: AuditEvent[]
}
