import { ClipboardList, RotateCcw } from 'lucide-react'
import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { useWorkspace } from '../../app/workspace'
import { DataTable, SearchField, type Column } from '../../components/ui/DataTable'
import { DetailLink, Identifier } from '../../components/ui/DocumentUI'
import { Badge, Button, Card, ContentState, Field, LinkButton, PageHeading, Unavailable } from '../../components/ui/Primitives'
import type { AuditEvent } from '../../types/workspace'
import { formatDate, formatTime, searchText } from '../../utils/format'

const parent = { label: 'Journal d’audit', to: '/administration/audit' }
const initialFilters = { actor: '', action: 'all', result: 'all', from: '', to: '' }

function AuditResult({ result }: { result: AuditEvent['result'] }) {
  return <Badge tone={result === 'success' ? 'success' : 'danger'}>{result === 'success' ? 'Réussite' : 'Refus'}</Badge>
}

export function AuditPage() {
  const { data } = useWorkspace()
  const [filters, setFilters] = useState(initialFilters)
  const events = data?.audit ?? []
  const actions = [...new Set(events.map((record) => record.action))].sort((a, b) => a.localeCompare(b, 'fr'))
  const invalidRange = !!(filters.from && filters.to && filters.from > filters.to)
  const rows = events.filter((record) => {
    const day = record.date.slice(0, 10)
    return !invalidRange && searchText(record.actor).includes(searchText(filters.actor.trim())) &&
      (filters.action === 'all' || record.action === filters.action) &&
      (filters.result === 'all' || record.result === filters.result) &&
      (!filters.from || day >= filters.from) && (!filters.to || day <= filters.to)
  })
  const columns: Column<AuditEvent>[] = [
    { id: 'date', label: 'Horodatage (UTC)', cell: (row) => <span className="stacked-cell"><strong>{formatDate(row.date)}</strong><small>{formatTime(row.date)}</small></span> },
    { id: 'actor', label: 'Acteur', cell: (row) => row.actor },
    { id: 'action', label: 'Action', cell: (row) => <strong>{row.action}</strong> },
    { id: 'resource', label: 'Ressource', cell: (row) => row.resource },
    { id: 'result', label: 'Résultat', cell: (row) => <AuditResult result={row.result} /> },
    { id: 'actions', label: 'Actions', cell: (row) => <DetailLink to={parent.to + '/' + row.id} label={'Ouvrir l’événement ' + row.id} /> },
  ]
  return <>
    <PageHeading title="Journal d’audit" description="Consultez les événements associés aux opérations sensibles." />
    <Card title="Filtres" actions={<Button variant="ghost" onClick={() => setFilters(initialFilters)} icon={<RotateCcw size={16} aria-hidden="true" />}>Réinitialiser</Button>}>
      <div className="audit-filters">
        <div className="field"><span>Acteur</span>
          <SearchField label="Rechercher par acteur" placeholder="Nom ou adresse e-mail" value={filters.actor} onChange={(actor) => setFilters({ ...filters, actor })} />
        </div>
        <Field label="Action" id="audit-action"><select className="control" id="audit-action" value={filters.action}
          onChange={(event) => setFilters({ ...filters, action: event.target.value })}>
          <option value="all">Toutes les actions</option>
          {actions.map((action) => <option value={action} key={action}>{action}</option>)}
        </select></Field>
        <Field label="Résultat" id="audit-result"><select className="control" id="audit-result" value={filters.result}
          onChange={(event) => setFilters({ ...filters, result: event.target.value })}>
          <option value="all">Tous les résultats</option><option value="success">Réussite</option><option value="denied">Refus</option>
        </select></Field>
        <Field label="Du (UTC)" id="audit-from"><input className="control" id="audit-from" type="date" value={filters.from}
          onChange={(event) => setFilters({ ...filters, from: event.target.value })} /></Field>
        <Field label="Au (UTC)" id="audit-to" error={invalidRange ? 'La date de fin précède la date de début.' : undefined}>
          <input className="control" id="audit-to" type="date" value={filters.to} aria-invalid={invalidRange}
            aria-describedby={invalidRange ? 'audit-to-error' : undefined} onChange={(event) => setFilters({ ...filters, to: event.target.value })} />
        </Field>
      </div>
    </Card>
    <Card title="Événements" className="table-card" actions={data && <span className="count-label" role="status">{rows.length} résultat{rows.length === 1 ? '' : 's'}</span>}>
      {!data ? <div className="panel-padding"><Unavailable>La consultation du journal nécessite l’API d’audit.</Unavailable></div>
        : rows.length ? <DataTable rows={rows} columns={columns} label="Événements d’audit" />
          : <ContentState icon={ClipboardList} title="Aucun événement correspondant">Modifiez les filtres pour élargir la recherche.</ContentState>}
    </Card>
  </>
}

export function AuditDetailsPage() {
  const { data } = useWorkspace()
  const { id } = useParams()
  const event = data?.audit.find((row) => row.id === id)
  if (!event) return <>
    <PageHeading title="Détails de l’événement" parents={[parent]} />
    <ContentState icon={ClipboardList} title="Événement indisponible" action={<LinkButton to={parent.to}>Revenir au journal</LinkButton>} />
  </>
  return <>
    <PageHeading title="Détails de l’événement" description={event.action + ' · ' + event.id} parents={[parent]} actions={<AuditResult result={event.result} />} />
    <Card title="Trace de l’opération">
      <dl className="details-list">
        <div><dt>Acteur</dt><dd>{event.actor}</dd></div>
        <div><dt>Action</dt><dd>{event.action}</dd></div>
        <div><dt>Ressource</dt><dd>{event.resource}</dd></div>
        <div><dt>Résultat</dt><dd><AuditResult result={event.result} /></dd></div>
        <div><dt>Horodatage</dt><dd>{formatDate(event.date)} · {formatTime(event.date)}</dd></div>
        <div><dt>Adresse IP</dt><dd>{event.ip}</dd></div>
        <Identifier label="Identifiant de requête" value={event.requestId} />
      </dl>
    </Card>
  </>
}
