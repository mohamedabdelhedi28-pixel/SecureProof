import { useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { useWorkspace } from '../../app/workspace'
import { DataTable } from '../../components/ui/DataTable'
import { FileName, Identifier } from '../../components/ui/DocumentUI'
import { Badge, Button, Card, ContentState, Field, LinkButton, Notice, PageHeading } from '../../components/ui/Primitives'
import { createDistribution, distributionsFor, downloadCopy, listCopies, listRecipients, revokeDistribution } from '../../services/businessApi'
import { uuidPattern } from '../../services/contract'
import { formatDate, formatTime } from '../../utils/format'
import { useDocument, useDocuments, useQuery } from '../documents/useDocuments'
import { ActionError, ConfirmedAction, PdfDownload, QueryContent, useOperation } from './Operations'

const distributionsParent = { to: '/distributions', label: 'Distributions' }
const copiesParent = { to: '/copies', label: 'Mes copies' }
const loadRecipients = (_key: string, signal: AbortSignal) => listRecipients(signal)
const loadCopies = (_key: string, signal: AbortSignal) => listCopies(signal)
const withDocument = (path: string, id: string) => path + '?document=' + encodeURIComponent(id)
const dateText = (date: string) => formatDate(date) + ' · ' + formatTime(date)

function AccessBadge({ active }: { active: boolean }) {
  return <Badge tone={active ? 'success' : 'warning'}>{active ? 'Accès actif' : 'Accès révoqué'}</Badge>
}

function LookupDocument({ current, onSelect, protectedOnly = false }: {
  current: string; onSelect: (id: string) => void; protectedOnly?: boolean
}) {
  const { identity } = useWorkspace()
  const canList = identity?.role === 'ADMIN' || identity?.role === 'EMETTEUR'
  const documents = useDocuments(canList)
  const [input, setInput] = useState(current)
  const canLookup = identity?.role === 'ADMIN' || identity?.role === 'ANALYSTE'
  return <Card title="Document source" className="form-stack">
    {canList && <QueryContent query={documents}>{(docs) => {
      const options = protectedOnly ? docs.filter((doc) => doc.protectedHash) : docs
      return options.length ? <Field label="Choisir dans mes documents" id="distribution-document">
        <select id="distribution-document" className="control" value={options.some((doc) => doc.id === current) ? current : ''}
          onChange={(event) => { setInput(event.target.value); onSelect(event.target.value) }}>
          <option value="">Sélectionner un document</option>
          {options.map((doc) => <option key={doc.id} value={doc.id}>{doc.name}</option>)}
        </select>
      </Field> : <ContentState title={protectedOnly ? 'Aucun document protégé' : 'Aucun document'}>
        {protectedOnly ? 'Importez un PDF pour créer une version protégée.' : 'Vos documents importés apparaîtront ici.'}
      </ContentState>
    }}</QueryContent>}
    {canLookup && <form method="post" className="form-stack" onSubmit={(event) => {
      event.preventDefault()
      if (uuidPattern.test(input.trim())) onSelect(input.trim())
    }}>
      <Field label="Rechercher par UUID du document" id="distribution-document-id">
        <input id="distribution-document-id" className="control" value={input} onChange={(event) => setInput(event.target.value)}
          pattern={uuidPattern.source} required />
      </Field>
      <div><Button type="submit" variant="secondary">Ouvrir le document</Button></div>
    </form>}
  </Card>
}

export function LiveDistributions() {
  const { identity } = useWorkspace()
  const [search, setSearch] = useSearchParams()
  const documentId = search.get('document') ?? ''
  const rows = useQuery(uuidPattern.test(documentId) ? documentId : null, distributionsFor)
  return <>
    <PageHeading title="Distributions" description="Consultez les copies par document et par destinataire."
      actions={identity?.role !== 'ANALYSTE' && <LinkButton variant="primary" to={withDocument('/distributions/nouvelle', documentId)}>Nouvelle distribution</LinkButton>} />
    <LookupDocument key={documentId} current={documentId} onSelect={(id) => {
      if (id === documentId) rows.retry(); else setSearch(id ? { document: id } : {})
    }} />
    <QueryContent query={rows}>{(records) => <Card title="Historique du document" className="table-card">
      {records.length ? <DataTable rows={records} label="Distributions par destinataire" columns={[
        { id: 'recipient', label: 'Destinataire', cell: (row) => <Link to={withDocument('/distributions/' + row.id, row.documentId)}>
          {row.recipientEmail || row.recipientId}
        </Link> },
        { id: 'date', label: 'Distribution', cell: (row) => dateText(row.distributedAt) },
        { id: 'access', label: 'Accès', cell: (row) => <AccessBadge active={row.active} /> },
        { id: 'downloads', label: 'Téléchargements', cell: (row) => row.downloads },
      ]} /> : <ContentState title="Aucune distribution">Aucune copie enregistrée pour ce document.</ContentState>}
    </Card>}</QueryContent>
  </>
}

export function LiveNewDistribution() {
  const [search, setSearch] = useSearchParams()
  const requested = search.get('document') ?? ''
  const documentId = uuidPattern.test(requested) ? requested : undefined
  const document = useDocument(documentId)
  const recipients = useQuery('recipients', loadRecipients)
  return <>
    <PageHeading title="Nouvelle distribution" parents={[distributionsParent]} description="Le serveur crée une copie distincte, marquée pour chaque destinataire." />
    <LookupDocument key={requested} current={requested} protectedOnly onSelect={(id) => {
      if (id === requested) document.retry(); else setSearch(id ? { document: id } : {})
    }} />
    <QueryContent query={document}>{(item) => !item.protectedHash
      ? <Notice tone="warning">Ce document n’a pas de version protégée à distribuer.</Notice>
      : <QueryContent query={recipients}>{(people) => <DistributionForm key={item.id} documentId={item.id} name={item.name} recipients={people} />}</QueryContent>}
    </QueryContent>
  </>
}

function DistributionForm({ documentId, name, recipients }: {
  documentId: string; name: string; recipients: Awaited<ReturnType<typeof listRecipients>>
}) {
  const [selected, setSelected] = useState<string[]>([])
  const [filter, setFilter] = useState('')
  const action = useOperation()
  const navigate = useNavigate()
  const filtered = recipients.filter((person) => person.email.toLowerCase().includes(filter.trim().toLowerCase()))
  return <Card title="Destinataires" description={name} className="form-stack">
    {recipients.length ? <form method="post" className="form-stack" onSubmit={(event) => {
      event.preventDefault()
      if (!selected.length || selected.length > 10) return
      void action.run(async (signal) => {
        await createDistribution(documentId, selected, signal)
        if (!signal.aborted) navigate(withDocument('/distributions', documentId))
      })
    }}>
      <Field label="Rechercher un destinataire" id="distribution-filter">
        <input className="control" id="distribution-filter" type="search" value={filter} onChange={(event) => setFilter(event.target.value)} />
      </Field>
      <fieldset className="form-stack" disabled={action.running}>
        <legend>{selected.length} sur 10 destinataires sélectionnés</legend>
        {filtered.map((person) => <label key={person.id}><input type="checkbox" checked={selected.includes(person.id)}
          disabled={selected.length >= 10 && !selected.includes(person.id)}
          onChange={(event) => setSelected(event.target.checked ? [...selected, person.id] : selected.filter((id) => id !== person.id))} /> {person.email}</label>)}
        {!filtered.length && <p>Aucun destinataire correspondant.</p>}
      </fieldset>
      <ActionError error={action.error} />
      <div><Button type="submit" disabled={action.blocked || selected.length === 0}>{action.running ? 'Génération des copies…' : 'Créer les copies'}</Button></div>
    </form> : <ContentState title="Aucun destinataire disponible">Seuls les comptes destinataires actifs sont proposés.</ContentState>}
  </Card>
}

export function LiveDistributionDetails() {
  const { id } = useParams()
  const { identity } = useWorkspace()
  const [search] = useSearchParams()
  const documentId = search.get('document') ?? ''
  const query = useQuery(uuidPattern.test(documentId) ? documentId : null, distributionsFor)
  const back = documentId ? withDocument('/distributions', documentId) : '/distributions'
  return <>
    <PageHeading title="Détail de la distribution" parents={[{ ...distributionsParent, to: back }]} />
    <QueryContent query={query} idle={<ContentState title="Document source requis" action={<LinkButton to={back}>Voir les distributions</LinkButton>} />}>
      {(records) => {
        const row = records.find((entry) => entry.id === id?.toLowerCase())
        return row ? <Card title={row.recipientEmail || 'Copie distribuée'} className="form-stack">
          <div><AccessBadge active={row.active} /></div>
          {!row.referenceIntegrity && <Notice tone="error">Le serveur signale un échec de vérification de la référence.</Notice>}
          <dl className="details-list">
            <div><dt>Distribuée le</dt><dd>{dateText(row.distributedAt)}</dd></div>
            <div><dt>Téléchargements</dt><dd>{row.downloads}</dd></div>
            {row.revokedAt && <div><dt>Révoquée le</dt><dd>{dateText(row.revokedAt)}</dd></div>}
            <Identifier label="SHA-256 de la copie" value={row.copySha256} />
            {(identity?.role === 'ADMIN' || identity?.role === 'ANALYSTE') && row.fingerprintId && <Identifier label="Fingerprint" value={row.fingerprintId} />}
          </dl>
          {identity?.role !== 'ANALYSTE' && <LinkButton to={'/documents/' + row.documentId}>Consulter le document source</LinkButton>}
          {row.active && identity?.role !== 'ANALYSTE' && <ConfirmedAction label="Révoquer l’accès" title="Révoquer cette copie ?" reauthenticate
            operation={async (signal) => { await revokeDistribution(row.id, signal); query.retry() }}>
            La révocation empêche les prochains téléchargements. Les copies déjà téléchargées restent en possession du destinataire.
          </ConfirmedAction>}
        </Card> : <ContentState title="Distribution indisponible" action={<LinkButton to={back}>Voir les distributions</LinkButton>} />
      }}
    </QueryContent>
  </>
}

export function LiveCopies() {
  const query = useQuery('copies', loadCopies)
  return <>
    <PageHeading title="Mes copies" description="Consultez les copies attribuées à votre compte." />
    <QueryContent query={query}>{(copies) => <Card className="table-card" title="Copies attribuées">
      {copies.length ? <DataTable rows={copies} label="Mes copies" columns={[
        { id: 'file', label: 'Document', cell: (row) => <FileName name={row.filename || 'Document indisponible'} to={'/copies/' + row.id} /> },
        { id: 'date', label: 'Distribuée le', cell: (row) => dateText(row.distributedAt) },
        { id: 'status', label: 'Statut', cell: (row) => <AccessBadge active={row.active} /> },
      ]} /> : <ContentState title="Aucune copie">Les copies attribuées apparaîtront ici.</ContentState>}
    </Card>}</QueryContent>
  </>
}

export function LiveCopyDetails() {
  const { id } = useParams()
  const query = useQuery('copies', loadCopies)
  const [gone, setGone] = useState<string>()
  return <>
    <PageHeading title="Détail de la copie" parents={[copiesParent]} />
    <QueryContent query={query}>{(copies) => {
      const copy = copies.find((row) => row.id === id?.toLowerCase())
      if (!copy) return <ContentState title="Copie indisponible" action={<LinkButton to="/copies">Voir mes copies</LinkButton>} />
      const active = copy.active && gone !== copy.id
      return <Card title={copy.filename || 'Copie attribuée'} className="form-stack">
        <div><AccessBadge active={active} /></div>
        <p>Distribuée le {dateText(copy.distributedAt)}</p>
        {copy.revokedAt && <p>Révoquée le {dateText(copy.revokedAt)}</p>}
        {active ? <PdfDownload label="Télécharger ma copie" filename={copy.filename}
          load={(signal) => downloadCopy(copy.id, signal)} onGone={() => setGone(copy.id)} />
          : <Notice tone="warning">L’accès a été révoqué. Cette copie ne peut plus être téléchargée.</Notice>}
      </Card>
    }}</QueryContent>
  </>
}
