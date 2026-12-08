import { useState, type FormEvent } from 'react'
import { useParams } from 'react-router-dom'
import { DataTable, Pagination } from '../../components/ui/DataTable'
import { Identifier } from '../../components/ui/DocumentUI'
import { Badge, Button, Card, ContentState, Dialog, Field, Notice, PageHeading } from '../../components/ui/Primitives'
import { auditTypes, listAudit, verifyAudit, type AuditEntry } from '../../services/businessApi'
import { formatDate, formatTime } from '../../utils/format'
import { useQuery } from '../documents/useDocuments'
import { ActionError, QueryContent, useOperation } from './Operations'

const pageSize = 20
const loadAudit = (key: string, signal: AbortSignal) => listAudit(Object.fromEntries(new URLSearchParams(key)), signal)

function ChainStatus() {
  const operation = useOperation()
  const [result, setResult] = useState<Awaited<ReturnType<typeof verifyAudit>> | null>(null)
  return <Card title="Intégrité du journal" className="form-stack">
    <div><Button variant="secondary" disabled={operation.blocked} onClick={() => void operation.run(async (signal) => {
      setResult(null)
      const checked = await verifyAudit(signal)
      if (!signal.aborted) setResult(checked)
    })}>{operation.running ? 'Vérification…' : 'Vérifier la chaîne d’audit'}</Button></div>
    <ActionError error={operation.error} />
    {result && <>
      <Notice tone={result.valid ? 'success' : 'error'}>
        {result.valid ? 'Le serveur confirme l’intégrité de la chaîne.' : 'Le serveur a détecté une rupture dans la chaîne.'}
      </Notice>
      <dl className="identifier-list"><Identifier label={'HMAC en tête · Séquence ' + result.headSequence} value={result.headHmac} /></dl>
    </>}
  </Card>
}

function EventDetails({ row, close }: { row: AuditEntry; close: () => void }) {
  return <Dialog title={'Événement d’audit ' + row.id} onClose={close} footer={<Button variant="secondary" onClick={close}>Fermer le détail</Button>}>
    <dl className="details-list">
      <div><dt>Date</dt><dd>{formatDate(row.timestamp)} · {formatTime(row.timestamp)}</dd></div>
      <div><dt>Type</dt><dd>{row.type}</dd></div>
      <div><dt>Acteur</dt><dd>{row.actor}</dd></div>
      <div><dt>Résultat</dt><dd>{row.outcome}</dd></div>
      <div><dt>Adresse source</dt><dd>{row.sourceIp}</dd></div>
      <div><dt>Détail</dt><dd>{row.detail}</dd></div>
      <Identifier label="Identifiant de requête" value={row.requestId} />
      <Identifier label="HMAC de l’événement" value={row.hmac} />
    </dl>
  </Dialog>
}

export function LiveAudit() {
  const { id } = useParams()
  const [eventId, setEventId] = useState<string | null>(id ?? null)
  const [page, setPage] = useState(1)
  const [filters, setFilters] = useState<Record<string, string>>({})
  const [filterError, setFilterError] = useState('')
  const key = new URLSearchParams({ ...filters, limit: String(pageSize), offset: String((page - 1) * pageSize) }).toString()
  const query = useQuery(key, loadAudit)

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const next = Object.fromEntries([...new FormData(event.currentTarget)].map(([name, value]) => [name, String(value).trim()]).filter(([, value]) => value))
    if (next.from && next.to && next.from > next.to) {
      setFilterError('La date de début doit précéder ou être égale à la date de fin.')
      return
    }
    setEventId(null)
    setFilterError('')
    setPage(1)
    setFilters(next)
    query.retry()
  }

  return <>
    <PageHeading title="Journal d’audit" description="Consultez les événements enregistrés et contrôlez l’intégrité de la chaîne." />
    <Card title="Filtres du journal">
      <form method="post" className="form-stack" onSubmit={submit} onReset={() => {
        setFilters({}); setFilterError(''); setEventId(null); setPage(1); query.retry()
      }}>
        <div className="split-layout">
          <Field label="Type" id="audit-type"><select className="control" id="audit-type" name="type">
            <option value="">Tous les types</option>{auditTypes.map((type) => <option key={type}>{type}</option>)}
          </select></Field>
          <Field label="Acteur" id="audit-actor"><input className="control" id="audit-actor" name="actor" maxLength={128} /></Field>
          <Field label="Résultat" id="audit-outcome"><select className="control" id="audit-outcome" name="outcome">
            <option value="">Tous les résultats</option>
            <option value="SUCCESS">Succès</option><option value="FAILURE">Échec</option><option value="ALERT">Alerte</option>
          </select></Field>
          <Field label="Texte dans le détail" id="audit-search"><input className="control" id="audit-search" name="q" maxLength={128} /></Field>
          <Field label="Du (UTC)" id="audit-from"><input className="control" id="audit-from" name="from" type="date" /></Field>
          <Field label="Au (UTC, inclus)" id="audit-to"><input className="control" id="audit-to" name="to" type="date" /></Field>
        </div>
        {filterError && <Notice tone="error">{filterError}</Notice>}
        <div className="form-actions"><Button type="reset" variant="secondary">Réinitialiser</Button><Button type="submit">Appliquer les filtres</Button></div>
      </form>
    </Card>
    <QueryContent query={query}>{({ total, entries }) => {
      const selected = entries.find((row) => row.id === eventId)
      return <Card title="Événements" className="table-card">
        {entries.length ? <DataTable rows={entries} label="Événements d’audit" columns={[
          { id: 'timestamp', label: 'Date', cell: (row) => formatDate(row.timestamp) + ' · ' + formatTime(row.timestamp) },
          { id: 'type', label: 'Événement', cell: (row) => row.type },
          { id: 'actor', label: 'Acteur', cell: (row) => row.actor },
          { id: 'outcome', label: 'Résultat', cell: (row) => <Badge tone={row.outcome === 'SUCCESS' ? 'success' : 'warning'}>{row.outcome}</Badge> },
          { id: 'actions', label: 'Actions', cell: (row) => <Button variant="secondary" aria-label={'Détail de l’événement ' + row.id}
            onClick={() => setEventId(row.id)}>Détail</Button> },
        ]} /> : <ContentState title="Aucun événement sur cette page" />}
        {selected ? <EventDetails row={selected} close={() => setEventId(null)} /> :
          eventId && <Notice>L’événement n’est pas dans la page de résultats actuelle.</Notice>}
        {total > 0 && <Pagination count={total} page={page} pageSize={pageSize} onChange={(next) => { setPage(next); setEventId(null) }} />}
      </Card>
    }}</QueryContent>
    <ChainStatus />
  </>
}
