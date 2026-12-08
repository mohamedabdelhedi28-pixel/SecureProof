import { Download, FileSearch, FileText, Fingerprint, Search, ShieldCheck } from 'lucide-react'
import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { useWorkspace } from '../../app/workspace'
import { DataTable, SearchField, type Column } from '../../components/ui/DataTable'
import { attributionVerdicts, DetailLink, FileName, Identifier, integrityVerdicts } from '../../components/ui/DocumentUI'
import { Badge, Button, Card, ContentState, LinkButton, Notice, PageHeading, Unavailable } from '../../components/ui/Primitives'
import { PdfSubmission } from '../../components/ui/PdfSubmission'
import type { Investigation } from '../../types/workspace'
import { formatDate, formatTime, searchText } from '../../utils/format'

const parent = { label: 'Investigations', to: '/investigations' }

export function InvestigationsPage() {
  const { data, identity } = useWorkspace()
  const [query, setQuery] = useState('')
  const [verdict, setVerdict] = useState('all')
  const rows = (data?.investigations ?? []).filter((row) => (verdict === 'all' || row.attribution === verdict) &&
    searchText(row.fileName + ' ' + row.id).includes(searchText(query.trim())))
  const columns: Column<Investigation>[] = [
    { id: 'file', label: 'PDF examiné', cell: (row) => <FileName name={row.fileName} secondary={row.id} to={'/investigations/' + row.id} /> },
    { id: 'date', label: 'Date', cell: (row) => formatDate(row.date) },
    { id: 'integrity', label: 'Intégrité', cell: (row) => <Badge tone={integrityVerdicts[row.integrity].tone}>{integrityVerdicts[row.integrity].label}</Badge> },
    { id: 'attribution', label: 'Attribution', cell: (row) => <Badge tone={attributionVerdicts[row.attribution].tone}>{attributionVerdicts[row.attribution].label}</Badge> },
    { id: 'actions', label: 'Actions', cell: (row) => <DetailLink to={'/investigations/' + row.id} label={'Ouvrir l’investigation ' + row.id} /> },
  ]
  return <>
    <PageHeading title="Investigations" description="Consultez l’historique des analyses de PDF suspects."
      actions={identity?.role === 'ANALYSTE' && <LinkButton to="/investigations/nouvelle" variant="primary" icon={<FileSearch size={18} aria-hidden="true" />}>Nouvelle investigation</LinkButton>} />
    <Card title="Historique des investigations" className="table-card">
      <div className="table-toolbar">
        <SearchField label="Rechercher une investigation" value={query} onChange={setQuery} />
        <label className="compact-select"><span className="sr-only">Niveau d’attribution</span><select value={verdict} onChange={(event) => setVerdict(event.target.value)}>
          <option value="all">Toutes les attributions</option>
          {Object.entries(attributionVerdicts).map(([key, value]) => <option value={key} key={key}>{value.label}</option>)}
        </select></label>
      </div>
      {!data ? <div className="panel-padding"><Unavailable>L’historique nécessite le service d’investigation.</Unavailable></div>
        : rows.length > 0 ? <DataTable rows={rows} columns={columns} label="Historique des investigations" />
        : <ContentState icon={Search} title="Aucune investigation trouvée">Modifiez la recherche ou le niveau d’attribution.</ContentState>}
    </Card>
  </>
}

export function NewInvestigationPage() {
  return <>
    <PageHeading title="Nouvelle investigation" description="Soumettez un document suspect pour analyse et corrélation des indices." parents={[parent]} />
    <PdfSubmission title="PDF suspect" description="Le fichier sélectionné reste dans cette page pendant les contrôles locaux."
      notice="L’analyse et la production du rapport nécessitent le moteur PDF et le service d’investigation."
      action="Soumettre pour analyse" backTo="/investigations"
      guidance={<ul className="guidance-list"><li>Le fichier est limité à 20 Mio.</li><li>Le serveur vérifie l’intégrité et analyse les marqueurs.</li>
        <li>Le rapport présente séparément l’intégrité et la confiance d’attribution.</li>
        <li>Une attribution technique porte sur la distribution d’une copie.</li></ul>} />
  </>
}

function InvestigationResults({ investigation }: { investigation: Investigation }) {
  const integrity = integrityVerdicts[investigation.integrity]
  const attribution = attributionVerdicts[investigation.attribution]
  return <>
    <Notice title="Résultats de démonstration">Ces verdicts illustrent le format du rapport. Aucune analyse PDF n’a été exécutée.</Notice>
    <div className="result-grid">
      <Card title="Intégrité du PDF" actions={<ShieldCheck size={21} aria-hidden="true" />}>
        <Badge tone={integrity.tone}>{integrity.label}</Badge>
        <p className="muted mt-3">Comparaison binaire avec la version de référence identifiée.</p>
      </Card>
      <Card title="Confiance d’attribution" actions={<Fingerprint size={21} aria-hidden="true" />}>
        <Badge tone={attribution.tone}>{attribution.label}</Badge>
        <p className="muted mt-3">Estimation technique fondée sur la concordance des marqueurs et de l’historique de distribution.</p>
      </Card>
    </div>
    <Card title="Éléments d’analyse">
      <p className="card-summary">{investigation.summary}</p>
      <dl className="details-list">{investigation.evidence.map((entry) =>
        <div key={entry.label}><dt>{entry.label}</dt><dd>{entry.value}</dd></div>)}</dl>
    </Card>
  </>
}

export function InvestigationDetailsPage({ report = false }: { report?: boolean }) {
  const { data } = useWorkspace()
  const { id } = useParams()
  const investigation = data?.investigations.find((row) => row.id === id)
  if (!investigation) return <>
    <PageHeading title={report ? 'Rapport d’investigation' : 'Détails de l’investigation'} parents={[parent]} />
    <ContentState icon={FileSearch} title="Investigation indisponible" action={<LinkButton to={parent.to}>Revenir à l’historique</LinkButton>} />
  </>
  const detail = '/investigations/' + investigation.id
  return <>
    <PageHeading title={report ? 'Rapport d’investigation' : 'Détails de l’investigation'}
      description={investigation.fileName + ' · ' + investigation.id}
      parents={report ? [parent, { label: 'Détails', to: detail }] : [parent]}
      actions={report ? <Button disabled icon={<Download size={17} aria-hidden="true" />}>Exporter le rapport PDF</Button>
        : <LinkButton to={detail + '/rapport'} icon={<FileText size={17} aria-hidden="true" />}>Voir le rapport</LinkButton>} />
    {report && <Card title="Références du rapport">
      <dl className="overview-details"><div><dt>Identifiant</dt><dd>{investigation.id}</dd></div>
        <div><dt>Horodatage</dt><dd>{formatDate(investigation.date)} · {formatTime(investigation.date)}</dd></div></dl>
      <dl className="identifier-list"><Identifier label="SHA-256 du rapport d’exemple" value={investigation.reportHash} /></dl>
    </Card>}
    <InvestigationResults investigation={investigation} />
    {report && <Unavailable>L’export PDF nécessite un rapport généré et horodaté par le serveur.</Unavailable>}
  </>
}
