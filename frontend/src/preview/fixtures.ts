import type { DocumentRecord, Identity, TargetRole, WorkspaceData } from '../types/workspace'

const hashA = '09ac8c2baeadb17e7f7343ce38dc4e74eb6cf11d44f1ba1f3b9d245fad32c77e'
const hashB = 'a94bdc7259cd44c6e12a3398069fab21826c98d1b93ad7cf98402b78f3ad42e7'
const hashC = '4c113f3ae2bd6ce2aa11d297ef2d26a909e94bc24dae16a9c518e6344c0435ef'
const idPrefix = 'c2eb728f-e79f-4d2f-a504-a527f3a4000'

const recipientA = { id: 'dest-01', name: 'Amira Trabelsi', email: 'amira.trabelsi@example.test' }
const recipientB = { id: 'dest-02', name: 'Youssef Gharbi', email: 'youssef.gharbi@example.test' }
const recipientC = { id: 'dest-03', name: 'Nour Mejri', email: 'nour.mejri@example.test' }
const recipientD = { id: 'dest-04', name: 'Salma Mansour', email: 'salma.mansour@example.test' }

export const previewIdentities: Record<TargetRole, Identity> = {
  EMETTEUR: { role: 'EMETTEUR', name: 'Lina Ben Salem', email: 'lina.bensalem@example.test' },
  DESTINATAIRE: { role: 'DESTINATAIRE', name: recipientA.name, email: recipientA.email },
  ANALYSTE: { role: 'ANALYSTE', name: 'Yasmine Kefi', email: 'yasmine.kefi@example.test' },
  ADMIN: { role: 'ADMIN', name: 'Karim Haddad', email: 'karim.haddad@example.test' },
}

const documents: DocumentRecord[] = [
  { id: idPrefix + '1', name: 'Rapport d’audit interne.pdf', category: 'Audit interne', date: '2026-12-06T10:17:00Z', size: 2516582, status: 'distributed', originalHash: hashA, protectedHash: hashB, embeddedId: '424ac892-bdf6-480b-9549-f5da6dbd3301' },
  { id: idPrefix + '2', name: 'Contrat de prestation.pdf', category: 'Juridique', date: '2026-12-05T09:06:00Z', size: 1279263, status: 'protected', originalHash: hashB, protectedHash: hashC, embeddedId: '424ac892-bdf6-480b-9549-f5da6dbd3302' },
  { id: idPrefix + '3', name: 'Dossier de conformité.pdf', category: 'Conformité', date: '2026-12-04T14:11:00Z', size: 912384, status: 'registered', originalHash: hashC },
  { id: idPrefix + '4', name: 'Note de cadrage.pdf', category: 'Gestion de projet', date: '2026-12-03T09:00:00Z', size: 696320, status: 'protected', originalHash: hashC, protectedHash: hashA, embeddedId: '424ac892-bdf6-480b-9549-f5da6dbd3304' },
  { id: idPrefix + '5', name: 'Accord de confidentialité.pdf', category: 'Juridique', date: '2026-12-02T11:03:00Z', size: 431104, status: 'distributed', originalHash: hashB, protectedHash: hashC, embeddedId: '424ac892-bdf6-480b-9549-f5da6dbd3305' },
  { id: idPrefix + '6', name: 'Synthèse des risques.pdf', category: 'Sécurité applicative', date: '2026-11-30T16:37:00Z', size: 1648640, status: 'registered', originalHash: hashA },
  { id: idPrefix + '7', name: 'Plan de continuité.pdf', category: 'Exploitation', date: '2026-11-28T09:10:00Z', size: 3460301, status: 'distributed', originalHash: hashA, protectedHash: hashC, embeddedId: '424ac892-bdf6-480b-9549-f5da6dbd3307' },
  { id: idPrefix + '8', name: 'Guide de classification.pdf', category: 'Gouvernance', date: '2026-11-26T13:25:00Z', size: 815104, status: 'registered', originalHash: hashB },
]

export const previewData: WorkspaceData = {
  documents,
  recipients: [recipientA, recipientB, recipientC, recipientD],
  distributions: [
    { id: 'dist-026', documentId: documents[0].id, documentName: documents[0].name, date: '2026-12-06T12:40:00Z', status: 'active',
      copies: [{ recipient: recipientA, downloadedAt: '2026-12-06T13:17:00Z', hash: hashC }, { recipient: recipientB, hash: hashB }] },
    { id: 'dist-024', documentId: documents[4].id, documentName: documents[4].name, date: '2026-12-03T10:18:00Z', status: 'active',
      copies: [{ recipient: recipientC, hash: hashA }] },
    { id: 'dist-019', documentId: documents[6].id, documentName: documents[6].name, date: '2026-11-29T15:29:00Z', status: 'revoked',
      copies: [{ recipient: recipientA, hash: hashB }] },
  ],
  copies: [
    { id: 'copie-026', name: documents[0].name, sender: previewIdentities.EMETTEUR.name, date: '2026-12-06T12:40:00Z', size: 2524160, hash: hashC, status: 'active' },
    { id: 'copie-019', name: documents[6].name, sender: previewIdentities.EMETTEUR.name, date: '2026-11-29T15:29:00Z', size: 3463168, hash: hashB, status: 'revoked' },
  ],
  investigations: [
    { id: 'INV-2026-014', fileName: 'Rapport transmis.pdf', date: '2026-12-07T09:02:00Z', integrity: 'modified', attribution: 'probable',
      summary: 'L’exemple illustre une référence connue associée à une empreinte binaire différente. Les indices disponibles soutiennent une attribution probable.',
      evidence: [
        { label: 'UUID extrait', value: documents[0].embeddedId ?? '' },
        { label: 'Empreinte de la référence', value: hashB },
        { label: 'Empreinte du fichier soumis', value: hashA },
        { label: 'Watermark', value: 'Indice partiel dans cet exemple' },
        { label: 'Fingerprint', value: 'Concordance incomplète' },
        { label: 'Distribution associée', value: 'dist-026 · piste à confirmer' },
      ], reportHash: hashC },
    { id: 'INV-2026-012', fileName: 'Copie de contrôle.pdf', date: '2026-12-03T15:38:00Z', integrity: 'intact', attribution: 'confirmed',
      summary: 'Cet exemple illustre une comparaison binaire concluante et une concordance des marqueurs et des références authentifiées.',
      evidence: [{ label: 'UUID extrait', value: documents[4].embeddedId ?? '' }, { label: 'Distribution associée', value: 'dist-024' },
        { label: 'Concordance des marqueurs', value: 'Complète dans cet exemple' }], reportHash: hashA },
    { id: 'INV-2026-009', fileName: 'Document numérisé.pdf', date: '2026-11-28T14:10:00Z', integrity: 'unextractable', attribution: 'inconclusive',
      summary: 'Aucun identifiant exploitable ne peut être présenté dans cet exemple. L’absence de marqueur ne permet pas d’écarter une fuite.',
      evidence: [{ label: 'UUID', value: 'Non extrait' }, { label: 'Référence de distribution', value: 'Indisponible' }], reportHash: hashB },
  ],
  accounts: [
    { id: 'compte-01', ...previewIdentities.ADMIN, role: 'ADMIN', status: 'active' },
    { id: 'compte-02', ...previewIdentities.EMETTEUR, role: 'EMETTEUR', status: 'active' },
    { id: 'compte-03', ...previewIdentities.ANALYSTE, role: 'ANALYSTE', status: 'active' },
    { id: 'compte-04', ...previewIdentities.DESTINATAIRE, role: 'DESTINATAIRE', status: 'active' },
    { ...recipientB, id: 'compte-05', role: 'DESTINATAIRE', status: 'active' },
    { ...recipientD, id: 'compte-06', role: 'DESTINATAIRE', status: 'inactive' },
  ],
  audit: [
    { id: 'evt-0141', date: '2026-12-07T09:02:00Z', actor: 'Yasmine Kefi', action: 'Investigation', resource: 'INV-2026-014', result: 'success', ip: '192.0.2.31', requestId: 'requete-exemple-0141' },
    { id: 'evt-0140', date: '2026-12-06T14:48:00Z', actor: 'Amira Trabelsi', action: 'Consultation de copie', resource: 'copie-019', result: 'denied', ip: '192.0.2.41', requestId: 'requete-exemple-0140' },
    { id: 'evt-0139', date: '2026-12-06T13:17:00Z', actor: 'Amira Trabelsi', action: 'Téléchargement', resource: 'copie-026', result: 'success', ip: '192.0.2.41', requestId: 'requete-exemple-0139' },
    { id: 'evt-0138', date: '2026-12-06T12:40:00Z', actor: 'Lina Ben Salem', action: 'Distribution', resource: 'dist-026', result: 'success', ip: '192.0.2.22', requestId: 'requete-exemple-0138' },
    { id: 'evt-0137', date: '2026-12-05T09:06:00Z', actor: 'Lina Ben Salem', action: 'Import PDF', resource: 'Contrat de prestation.pdf', result: 'success', ip: '192.0.2.22', requestId: 'requete-exemple-0137' },
    { id: 'evt-0136', date: '2026-12-04T16:05:00Z', actor: 'Karim Haddad', action: 'Désactivation de compte', resource: 'compte-06', result: 'success', ip: '192.0.2.11', requestId: 'requete-exemple-0136' },
  ],
}
