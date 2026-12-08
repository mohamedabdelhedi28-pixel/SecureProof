import { Ban, Check, Send, Users } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { useWorkspace } from '../../app/workspace'
import { DataTable, SearchField, type Column } from '../../components/ui/DataTable'
import { DetailLink, Identifier } from '../../components/ui/DocumentUI'
import { Badge, Button, Card, ContentState, Dialog, Field, LinkButton, Notice, PageHeading, Unavailable } from '../../components/ui/Primitives'
import type { Distribution } from '../../types/workspace'
import { formatDate, formatTime, initials, searchText } from '../../utils/format'

const parent = { to: '/distributions', label: 'Distributions' }

function DistributionStatus({ status }: { status: Distribution['status'] }) {
  return <Badge tone={status === 'active' ? 'success' : 'danger'}>{status === 'active' ? 'Active' : 'Révoquée'}</Badge>
}

export function DistributionsPage() {
  const { data } = useWorkspace()
  const [query, setQuery] = useState('')
  const [status, setStatus] = useState('all')
  const rows = (data?.distributions ?? []).filter((row) =>
    (status === 'all' || row.status === status) && searchText(row.documentName).includes(searchText(query.trim())))
  const columns: Column<Distribution>[] = [
    { id: 'file', label: 'Document', cell: (row) => <Link className="table-link" to={'/distributions/' + row.id}>{row.documentName}</Link> },
    { id: 'recipients', label: 'Destinataires', cell: (row) => row.copies.length },
    { id: 'date', label: 'Date de distribution', cell: (row) => formatDate(row.date) },
    { id: 'status', label: 'Statut', cell: (row) => <DistributionStatus status={row.status} /> },
    { id: 'actions', label: 'Actions', cell: (row) => <DetailLink to={'/distributions/' + row.id} label={'Ouvrir la distribution de ' + row.documentName} /> },
  ]

  return <>
    <PageHeading title="Distributions" description="Suivez les copies attribuées et les accès de vos destinataires."
      actions={<LinkButton to="/distributions/nouvelle" variant="primary" icon={<Send size={17} aria-hidden="true" />}>Nouvelle distribution</LinkButton>} />
    <Card title="Historique des distributions" className="table-card">
      <div className="table-toolbar">
        <SearchField value={query} onChange={setQuery} label="Rechercher une distribution" placeholder="Rechercher un document…" />
        <label className="compact-select"><span className="sr-only">Statut de la distribution</span>
          <select value={status} onChange={(event) => setStatus(event.target.value)}>
            <option value="all">Tous les statuts</option><option value="active">Actives</option><option value="revoked">Révoquées</option>
          </select>
        </label>
      </div>
      {!data ? <div className="panel-padding"><Unavailable>L’historique nécessite le service de distribution.</Unavailable></div>
        : rows.length > 0 ? <DataTable rows={rows} columns={columns} label="Historique des distributions" />
        : <ContentState icon={Send} title="Aucune distribution correspondante">Modifiez les critères pour élargir l’historique affiché.</ContentState>}
    </Card>
  </>
}

export function NewDistributionPage() {
  const { data, preview } = useWorkspace()
  const [params] = useSearchParams()
  const documents = data?.documents.filter((row) => row.protectedHash) ?? []
  const requestedId = params.get('document')
  const [documentId, setDocumentId] = useState(documents.find((row) => row.id === requestedId)?.id ?? '')
  const [query, setQuery] = useState('')
  const [selected, setSelected] = useState<string[]>([])
  const [review, setReview] = useState(false)
  const [error, setError] = useState('')
  const recipients = data?.recipients ?? []
  const shown = recipients.filter((recipient) => searchText(recipient.name + ' ' + recipient.email).includes(searchText(query.trim())))
  const selectedDocument = documents.find((document) => document.id === documentId)

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!preview) return
    if (!selected.length) {
      setError('Sélectionnez au moins un destinataire.')
      event.currentTarget.querySelector<HTMLInputElement>('input[type="search"]')?.focus()
      return
    }
    setError('')
    setReview(true)
  }

  return <>
    <PageHeading title="Nouvelle distribution" description="Choisissez un PDF protégé puis attribuez les copies aux destinataires." parents={[parent]} />
    <div className="split-layout">
      <Card title="Préparer les copies">
        <form className="form-stack" onSubmit={submit}>
          <Field label="Document protégé" id="distribution-document">
            <select className="control" id="distribution-document" required value={documentId} onChange={(event) => setDocumentId(event.target.value)}>
              <option value="">Choisir un document</option>
              {documents.map((document) => <option value={document.id} key={document.id}>{document.name}</option>)}
            </select>
          </Field>
          <fieldset className="recipients">
            <legend>Destinataires</legend>
            <SearchField label="Rechercher un destinataire" value={query} onChange={setQuery} />
            {error && <p className="field-error" role="alert">{error}</p>}
            <div className="recipient-options">{shown.map((recipient) => <label key={recipient.id} className="recipient-option">
              <input type="checkbox" checked={selected.includes(recipient.id)} onChange={(event) => {
                setSelected(event.target.checked ? [...selected, recipient.id] : selected.filter((id) => id !== recipient.id))
                setError('')
              }} />
              <span className="avatar" aria-hidden="true">{initials(recipient.name)}</span>
              <span><strong>{recipient.name}</strong><small>{recipient.email}</small></span>
            </label>)}
            {!shown.length && <p className="muted">{data ? 'Aucun destinataire correspondant.' : 'L’annuaire des destinataires est indisponible.'}</p>}</div>
          </fieldset>
          <Unavailable>La création des copies et l’attribution des accès nécessitent l’API de distribution.</Unavailable>
          <div className="form-actions">
            <LinkButton to="/distributions">Annuler</LinkButton>
            <Button type="submit" disabled={!preview} icon={<Check size={17} aria-hidden="true" />}>Vérifier la sélection</Button>
          </div>
        </form>
      </Card>
      <Card title="Récapitulatif" actions={<Users size={20} aria-hidden="true" />}>
        <dl className="details-list">
          <div><dt>Document protégé</dt><dd>{selectedDocument?.name ?? 'À sélectionner'}</dd></div>
          <div><dt>Destinataires sélectionnés</dt><dd aria-live="polite">{selected.length}</dd></div>
        </dl>
        <p className="muted mt-4">Dans le parcours cible, le serveur ajoute un filigrane invisible et une empreinte de traçabilité individuelle à chaque copie.</p>
      </Card>
    </div>
    {review && <Dialog title="Vérifier la distribution" onClose={() => setReview(false)} footer={<>
      <Button variant="secondary" onClick={() => setReview(false)}>Modifier la sélection</Button>
      <Button disabled>Générer les copies</Button>
    </>}>
      <p className="mb-3"><strong>{selectedDocument?.name}</strong></p>
      <ul className="guidance-list mb-4">{recipients.filter((recipient) => selected.includes(recipient.id)).map((recipient) =>
        <li key={recipient.id}>{recipient.name} · {recipient.email}</li>)}</ul>
      <Unavailable>Sélection d’aperçu uniquement. Aucune copie ne sera créée.</Unavailable>
    </Dialog>}
  </>
}

export function DistributionDetailsPage() {
  const { data } = useWorkspace()
  const { id } = useParams()
  const [confirm, setConfirm] = useState(false)
  const distribution = data?.distributions.find((row) => row.id === id)
  if (!distribution) return <>
    <PageHeading title="Détails de la distribution" parents={[parent]} />
    <ContentState icon={Send} title="Distribution indisponible" action={<LinkButton to={parent.to}>Revenir à l’historique</LinkButton>} />
  </>

  const rows = distribution.copies.map((copy) => ({ ...copy, id: copy.recipient.id }))
  const columns: Column<(typeof rows)[number]>[] = [
    { id: 'recipient', label: 'Destinataire', cell: ({ recipient }) => <div className="person-cell"><span className="avatar" aria-hidden="true">{initials(recipient.name)}</span>
      <div><strong>{recipient.name}</strong><small>{recipient.email}</small></div></div> },
    { id: 'download', label: 'Téléchargement', cell: (row) => row.downloadedAt ? <span className="stacked-cell">
      <Badge tone="success">Copie téléchargée</Badge>
      <small><time dateTime={row.downloadedAt}>{formatDate(row.downloadedAt)} · {formatTime(row.downloadedAt)}</time></small>
    </span> : <Badge>En attente</Badge> },
    { id: 'hash', label: 'Empreinte de la copie finale', cell: (row) => <dl className="table-identifier"><Identifier label="SHA-256 final" value={row.hash} /></dl> },
  ]

  return <>
    <PageHeading title="Détails de la distribution" description={distribution.documentName} parents={[parent]}
      actions={distribution.status === 'active' && <Button variant="secondary" icon={<Ban size={17} aria-hidden="true" />} onClick={() => setConfirm(true)}>Révoquer l’accès</Button>} />
    <Card title="Informations de distribution">
      <dl className="overview-details">
        <div><dt>Statut</dt><dd><DistributionStatus status={distribution.status} /></dd></div>
        <div><dt>Date de distribution</dt><dd>{formatDate(distribution.date)}</dd></div>
        <div><dt>Nombre de copies</dt><dd>{rows.length}</dd></div>
        <div><dt>Document source</dt><dd><Link className="table-link" to={'/documents/' + encodeURIComponent(distribution.documentId)}>Consulter la fiche</Link></dd></div>
      </dl>
    </Card>
    {distribution.status === 'revoked' && <Notice tone="warning" title="Accès révoqué dans cet exemple">Les copies déjà téléchargées restent chez leurs destinataires.</Notice>}
    <Card title="Copies par destinataire" className="table-card">
      <DataTable rows={rows} columns={columns} label="Copies individualisées" />
    </Card>
    {confirm && <Dialog title="Révoquer l’accès à la distribution" onClose={() => setConfirm(false)} footer={<>
      <Button variant="secondary" onClick={() => setConfirm(false)}>Annuler</Button><Button variant="danger" disabled>Confirmer la révocation</Button>
    </>}>
      <p className="mb-4">La révocation bloque les prochains téléchargements. Les copies déjà téléchargées restent chez leurs destinataires.</p>
      <Unavailable>La révocation doit être appliquée par le service de distribution.</Unavailable>
    </Dialog>}
  </>
}
