import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { DataTable } from '../../components/ui/DataTable'
import { Identifier } from '../../components/ui/DocumentUI'
import { PdfSubmission } from '../../components/ui/PdfSubmission'
import { Badge, Button, Card, ContentState, Field, LinkButton, Notice, PageHeading } from '../../components/ui/Primitives'
import { analysePdf, confidenceLabels, downloadReport, getAnalysis, listAnalyses, verdictLabels, type AnalysisEntry } from '../../services/businessApi'
import { uuidPattern } from '../../services/contract'
import { formatDate, formatTime } from '../../utils/format'
import { useQuery } from '../documents/useDocuments'
import { PdfDownload, QueryContent } from './Operations'

const parent = { to: '/investigations', label: 'Investigations' }
const loadAnalyses = (_key: string, signal: AbortSignal) => listAnalyses(signal)
const analysisLink = (id: string) => '/investigations/' + id

export function LiveInvestigations() {
  const query = useQuery('analyses', loadAnalyses)
  return <>
    <PageHeading title="Investigations" description="Retrouvez les analyses enregistrées et leurs rapports."
      actions={<LinkButton variant="primary" to="/investigations/nouvelle">Nouvelle investigation</LinkButton>} />
    <QueryContent query={query}>{(analyses) => <Card title="Historique des investigations" className="table-card">
      {analyses.length ? <DataTable rows={analyses} label="Historique des investigations" columns={[
        { id: 'id', label: 'Référence', cell: (row) => <Link to={analysisLink(row.id)}>{row.id}</Link> },
        { id: 'date', label: 'Date', cell: (row) => formatDate(row.analyzedAt) },
        { id: 'integrity', label: 'Intégrité du PDF', cell: (row) => verdictLabels[row.integrityStatus] },
        { id: 'attribution', label: 'Attribution', cell: (row) => confidenceLabels[row.confidence] },
      ]} /> : <ContentState title="Aucune investigation">Les analyses soumises apparaîtront ici.</ContentState>}
    </Card>}</QueryContent>
  </>
}

function AnalysisSummary({ row }: { row: AnalysisEntry }) {
  return <Card title="Résultats de l’investigation" className="form-stack">
    {!row.recordIntegrity && <Notice tone="error">Le contrôle d’intégrité de l’enregistrement a échoué. Les résultats peuvent être altérés.</Notice>}
    <div className="split-layout">
      <dl className="details-list">
        <div><dt>Intégrité du PDF</dt><dd><Badge tone={row.integrityStatus === 'INTACT' ? 'success' : 'neutral'}>{verdictLabels[row.integrityStatus]}</Badge></dd></div>
        <div><dt>Confiance d’attribution</dt><dd><Badge tone={row.confidence === 'CONFIRMED' ? 'success' : 'neutral'}>{confidenceLabels[row.confidence]}</Badge></dd></div>
        <div><dt>Analysé le</dt><dd>{formatDate(row.analyzedAt)} · {formatTime(row.analyzedAt)}</dd></div>
      </dl>
      <dl className="identifier-list">
        {row.documentId && <Identifier label="Document de référence" value={row.documentId} />}
        {row.distributionId && <Identifier label="Distribution associée" value={row.distributionId} />}
        <Identifier label="SHA-256 du PDF soumis" value={row.submittedSha256} />
        <Identifier label="SHA-256 du rapport" value={row.reportSha256} />
      </dl>
    </div>
    <p>La confiance est une estimation technique fondée sur les éléments disponibles.</p>
  </Card>
}

type AnalysisResult = Awaited<ReturnType<typeof analysePdf>>

export function LiveNewInvestigation() {
  const [documentId, setDocumentId] = useState('')
  const [result, setResult] = useState<AnalysisResult | null>(null)
  return <>
    <PageHeading title="Nouvelle investigation" parents={[parent]} description="Soumettez un PDF suspect pour évaluer son intégrité et son attribution." />
    {result ? <>
      <AnalysisSummary row={result} />
      <Card title="Éléments examinés" className="form-stack">
        <p>Candidats examinés · {result.candidatesExamined}</p>
        {result.truncated && <Notice tone="warning">L’examen est partiel. La limite de candidats a été atteinte.</Notice>}
        {result.techniquesFound.length > 0 && <p>Techniques détectées · {result.techniquesFound.join(' · ')}</p>}
        {result.reasons.length > 0 && <ul className="guidance-list">{result.reasons.map((reason, index) => <li key={index}>{reason}</li>)}</ul>}
        {result.suspects.length ? <DataTable rows={result.suspects} label="Éléments d’attribution" columns={[
          { id: 'recipient', label: 'Destinataire', cell: (row) => row.recipientEmail || row.recipientId },
          { id: 'distribution', label: 'Distribution', cell: (row) => <Link to={'/distributions/' + row.id + '?document=' + row.documentId}>{row.id}</Link> },
          { id: 'watermark', label: 'Watermark', cell: (row) => (row.watermarkDetected ? 'Détecté' : 'Absent') + ' · ' + row.watermarkScore.toLocaleString('fr-FR') },
          { id: 'fingerprint', label: 'Fingerprint', cell: (row) => <>{row.fingerprintId}<br />
            {row.fingerprintDetected ? 'Détecté' : 'Non détecté'} · {row.fingerprintBits} bits concordants</> },
          { id: 'exact', label: 'Copie exacte', cell: (row) => row.exactCopy ? 'Oui' : 'Non' },
          { id: 'reference', label: 'Référence intègre', cell: (row) => row.referenceIntegrity ? 'Oui' : 'Non' },
        ]} /> : <p>Aucun candidat n’a été retenu.</p>}
      </Card>
      <div className="form-actions">
        <Button variant="secondary" onClick={() => setResult(null)}>Soumettre un autre PDF</Button>
        <LinkButton to={analysisLink(result.id) + '/rapport'} variant="primary">Ouvrir le rapport</LinkButton>
      </div>
    </> : <PdfSubmission title="Fichier suspect" description="Le moteur valide le fichier et recherche les marqueurs compatibles."
      action="Lancer l’investigation" backTo="/investigations" notice="" historyLabel="Consulter les investigations"
      fields={<Field label="UUID du document de référence (facultatif)" id="analysis-document">
        <input id="analysis-document" className="control" value={documentId} pattern={uuidPattern.source}
          onChange={(event) => setDocumentId(event.target.value)} />
      </Field>}
      guidance={<p>Le document de référence permet de restreindre la recherche. Une attribution peut rester non concluante.</p>}
      onUpload={async (file, signal) => {
        const data = await analysePdf(file, documentId.trim(), signal)
        if (!signal.aborted) setResult(data)
      }} />}
  </>
}

export function LiveInvestigationDetails({ report = false }: { report?: boolean }) {
  const { id } = useParams()
  const query = useQuery(id ?? null, getAnalysis)
  return <>
    <PageHeading title={report ? 'Rapport d’investigation' : 'Détail de l’investigation'} parents={[parent]} />
    <QueryContent query={query}>{(row) => <>
      <AnalysisSummary row={row} />
      <Card title="Rapport PDF" className="form-stack">
        {report ? row.recordIntegrity
          ? <PdfDownload label="Télécharger le rapport PDF" filename={'rapport-investigation-' + row.id} load={(signal) => downloadReport(row.id, signal)} />
          : <Notice tone="warning">Le rapport est indisponible lorsque l’intégrité de l’enregistrement est compromise.</Notice>
          : <LinkButton to={analysisLink(row.id) + '/rapport'}>Consulter le rapport</LinkButton>}
        <p>Le détail des candidats est fourni à la soumission. Le rapport serveur conserve les éléments documentés de l’analyse.</p>
      </Card>
    </>}</QueryContent>
  </>
}
