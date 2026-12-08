import { useState } from 'react'
import { useParams, useSearchParams } from 'react-router-dom'
import { DataTable } from '../../components/ui/DataTable'
import { DocumentBadge, Identifier } from '../../components/ui/DocumentUI'
import { PdfSubmission } from '../../components/ui/PdfSubmission'
import { Badge, Button, Card, ContentState, Field, LinkButton, Notice, PageHeading } from '../../components/ui/Primitives'
import { downloadProtected, verificationHistory, verdictLabels, verifyPdf } from '../../services/businessApi'
import { uuidPattern } from '../../services/contract'
import { formatDate, formatTime } from '../../utils/format'
import { useDocument, useQuery } from '../documents/useDocuments'
import { PdfDownload, QueryContent } from './Operations'

export function LiveProtectionPage() {
  const { id } = useParams()
  const query = useDocument(id)
  return <>
    <PageHeading title="Protection du document" parents={[{ to: '/documents', label: 'Mes documents' }]} />
    <QueryContent query={query}>{(document) => <Card title={document.name} className="form-stack">
      <DocumentBadge status={document.status} />
      {document.techniques ? <p>Techniques appliquées lors de l’import · {document.techniques.join(' · ')}</p>
        : <Notice>Ce document a été enregistré sans version protégée.</Notice>}
      <dl className="identifier-list">
        <Identifier label="SHA-256 d’origine" value={document.originalHash} />
        <Identifier label="SHA-256 protégé" value={document.protectedHash} />
      </dl>
      {document.protectedHash && <PdfDownload label="Télécharger la version protégée" filename={document.name}
        load={(signal) => downloadProtected(document.id, signal)} />}
      <LinkButton to={'/documents/' + document.id}>Ouvrir le document</LinkButton>
    </Card>}</QueryContent>
  </>
}

type Verification = Awaited<ReturnType<typeof verifyPdf>>

export function LiveVerificationPage() {
  const [search, setSearch] = useSearchParams()
  const historyId = search.get('document') ?? ''
  const [input, setInput] = useState(historyId)
  const [result, setResult] = useState<Verification | null>(null)
  const history = useQuery(uuidPattern.test(historyId) ? historyId : null, verificationHistory)
  return <>
    <PageHeading title="Vérification d’intégrité" description="Soumettez un PDF au moteur de vérification ou consultez son historique." />
    {!result ? <PdfSubmission title="PDF à vérifier" description="Le verdict est calculé par le serveur."
      action="Vérifier le PDF" backTo="/tableau-de-bord" notice="" historyLabel="Revenir au tableau de bord"
      guidance={<p>Le moteur compare le fichier aux références autorisées et peut identifier les techniques détectées.</p>}
      onUpload={async (file, signal) => {
        const result = await verifyPdf(file, signal)
        if (signal.aborted) return
        setResult(result)
        if (result.document?.id === historyId) history.retry()
      }} /> : <Card title="Résultat de la vérification" className="form-stack">
      <div><Badge tone={result.status === 'INTACT' ? 'success' : 'warning'}>{verdictLabels[result.status]}</Badge></div>
      {!result.referenceIntegrity && <Notice tone="error">Le serveur signale une référence dont l’intégrité est compromise.</Notice>}
      <div>{formatDate(result.verifiedAt)} · {formatTime(result.verifiedAt)}</div>
      {result.techniquesFound.length > 0 && <p>Techniques détectées · {result.techniquesFound.join(' · ')}</p>}
      <dl className="identifier-list"><Identifier label="SHA-256 soumis" value={result.submittedSha256} /></dl>
      {result.document && <p>Document de référence · <bdi>{result.document.filename}</bdi></p>}
      {result.distribution && <dl className="details-list">
        <Identifier label="Copie associée" value={result.distribution.id} />
        <Identifier label="Identifiant du destinataire" value={result.distribution.recipientId} />
        <div><dt>Distribution</dt><dd>{formatDate(result.distribution.distributedAt)} · {result.distribution.active ? 'Accès actif' : 'Accès révoqué'}</dd></div>
      </dl>}
      <div className="form-actions">
        {result.document && <Button variant="secondary" onClick={() => {
          if (!result.document) return
          setInput(result.document.id)
          setSearch({ document: result.document.id })
          history.retry()
        }}>Voir l’historique du document</Button>}
        <Button onClick={() => setResult(null)}>Vérifier un autre PDF</Button>
      </div>
    </Card>}
    <Card title="Historique des vérifications" className="form-stack">
      <form method="post" className="form-stack" onSubmit={(event) => {
        event.preventDefault()
        if (!uuidPattern.test(input.trim())) return
        if (historyId === input.trim()) history.retry()
        else setSearch({ document: input.trim() })
      }}>
        <Field label="UUID du document" id="verification-document"><input id="verification-document" className="control" required
          value={input} onChange={(event) => setInput(event.target.value)} pattern={uuidPattern.source} /></Field>
        <div><Button type="submit" variant="secondary">Consulter l’historique</Button></div>
      </form>
      <QueryContent query={history}>{(rows) => rows.length ? <DataTable rows={rows} label="Historique des vérifications" columns={[
        { id: 'date', label: 'Date', cell: (row) => formatDate(row.verifiedAt) + ' · ' + formatTime(row.verifiedAt) },
        { id: 'verdict', label: 'Verdict', cell: (row) => verdictLabels[row.status] },
        { id: 'hash', label: 'SHA-256 soumis', cell: (row) => <code>{row.submittedSha256}</code> },
      ]} /> : <ContentState title="Aucune vérification">Aucun résultat enregistré pour ce document.</ContentState>}</QueryContent>
    </Card>
    {historyId && !uuidPattern.test(historyId) && <Notice tone="error">L’UUID du document est invalide.</Notice>}
  </>
}
