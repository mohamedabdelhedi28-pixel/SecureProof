import { ArrowDownUp, ArrowDownWideNarrow, FilePlus2, FileText, Files, SearchX, Send, ShieldCheck } from 'lucide-react'
import { useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router-dom'
import { ApiFailure } from '../../components/feedback/ApiFailure'
import { DocumentBadge, DetailLink, FileName, Identifier } from '../../components/ui/DocumentUI'
import { DataTable, Pagination, SearchField, type Column } from '../../components/ui/DataTable'
import { MetricGrid } from '../../components/ui/MetricGrid'
import { Button, Card, ContentState, Field, LinkButton, Loading, Notice, PageHeading, Skeleton } from '../../components/ui/Primitives'
import { PdfSubmission } from '../../components/ui/PdfSubmission'
import { useWorkspace } from '../../app/workspace'
import { uploadDocument } from '../../services/documentsApi'
import { deleteDocument, downloadProtected } from '../../services/businessApi'
import { uuidPattern } from '../../services/contract'
import { ConfirmedAction, PdfDownload } from '../live/Operations'
import { formatDate, formatSize, searchText } from '../../utils/format'
import type { DocumentRecord, DocumentStatus } from '../../types/workspace'
import { useDocument, useDocuments } from './useDocuments'

const documentsParent = { to: '/documents', label: 'Mes documents' }
const pageSize = 6
const statuses: ('all' | DocumentStatus)[] = ['all', 'registered', 'protected', 'distributed']
const sortLabels = { date: 'Date d’import', name: 'Nom du document', size: 'Taille' }

type SortKey = keyof typeof sortLabels
type Sort = { key: SortKey; direction: 'ascending' | 'descending' }

function documentLink(id: string) { return '/documents/' + encodeURIComponent(id) }

export function DocumentsPage() {
  const { data, identity, preview } = useWorkspace()
  const { result, retry } = useDocuments(!preview)
  const navigate = useNavigate()
  const [query, setQuery] = useState('')
  const [status, setStatus] = useState<(typeof statuses)[number]>('all')
  const [sort, setSort] = useState<Sort>({ key: 'date', direction: 'descending' })
  const [page, setPage] = useState(1)
  const loaded = preview ? data?.documents : result.status === 'ready' ? result.data : undefined
  const documents = loaded ?? []
  const filtered = documents.filter((row) =>
    (status === 'all' || row.status === status) &&
    searchText(row.name + ' ' + (row.category ?? '')).includes(searchText(query.trim())),
  ).sort((a, b) => {
    const order = sort.key === 'size' ? a.size - b.size
      : sort.key === 'date' ? Date.parse(a.date) - Date.parse(b.date)
      : a.name.localeCompare(b.name, 'fr')
    return sort.direction === 'ascending' ? order : -order
  })
  const visiblePage = Math.min(page, Math.max(1, Math.ceil(filtered.length / pageSize)))

  function setSortKey(key: SortKey) {
    setSort((current) => ({
      key,
      direction: key === current.key && current.direction === 'ascending' ? 'descending' : 'ascending',
    }))
    setPage(1)
  }

  function sortControls(key: SortKey) {
    return { sort: sort.key === key ? sort.direction : 'none' as const, onSort: () => setSortKey(key) }
  }

  const columns: Column<DocumentRecord>[] = [
    { id: 'file', label: sortLabels.name, ...sortControls('name'), cell: (row) => <FileName name={row.name || 'Document sans nom'} secondary={row.category} to={documentLink(row.id)} /> },
    { id: 'status', label: 'Statut', cell: (row) => <DocumentBadge status={row.status} /> },
    { id: 'modified', label: sortLabels.date, ...sortControls('date'), cell: (row) => formatDate(row.date) },
    { id: 'size', label: sortLabels.size, ...sortControls('size'), cell: (row) => formatSize(row.size) },
    { id: 'actions', label: 'Actions', cell: (row) => <DetailLink to={documentLink(row.id)} label={'Ouvrir ' + (row.name || 'le document sans nom')} /> },
  ]

  return <>
    <PageHeading title="Mes documents" description="Retrouvez vos PDF et suivez leur état de protection."
      actions={<LinkButton to="/documents/importer" variant="primary" icon={<FilePlus2 size={18} aria-hidden="true" />}>Importer un PDF</LinkButton>} />
    <MetricGrid metrics={[
      { label: 'Documents importés', value: loaded?.length ?? null, icon: Files },
      { label: 'Versions protégées', value: loaded ? documents.filter((row) => row.protectedHash).length : null, icon: ShieldCheck, tone: 'emerald' },
      preview ? { label: 'Documents distribués', value: loaded ? documents.filter((row) => row.status === 'distributed').length : null, icon: Send, tone: 'slate' }
        : { label: 'Documents sans protection', value: loaded ? documents.filter((row) => !row.protectedHash).length : null, icon: FileText, tone: 'slate' },
    ]} />
    <Card className="table-card">
      <div className="table-title"><h2>Bibliothèque</h2>{loaded && <span className="count-label">{documents.length} PDF</span>}</div>
      <div className="table-tabs" role="group" aria-label="Filtrer par statut">
        {statuses.filter((option) => preview || option !== 'distributed').map((option) => <button className={'table-tab' + (status === option ? ' is-active' : '')} type="button" key={option}
          aria-pressed={status === option} onClick={() => { setStatus(option); setPage(1) }}>
          {option === 'all' ? 'Tous les documents' : option === 'registered' ? 'Importés' : option === 'protected' ? 'Protégés' : 'Distribués'}
        </button>)}
      </div>
      <div className="table-toolbar">
        <SearchField value={query} label="Rechercher un document" placeholder="Rechercher par nom…" onChange={(value) => { setQuery(value); setPage(1) }} />
        <div className="toolbar-actions">
          <label className="compact-select"><ArrowDownWideNarrow size={16} aria-hidden="true" /><span className="sr-only">Trier par</span>
            <select value={sort.key} onChange={(event) => setSortKey(event.target.value as SortKey)}>
              {Object.entries(sortLabels).map(([key, value]) => <option key={key} value={key}>{value}</option>)}
            </select>
          </label>
          <Button variant="secondary" className="compact-sort" onClick={() => setSortKey(sort.key)}
            aria-label={sort.direction === 'ascending' ? 'Trier par ordre décroissant' : 'Trier par ordre croissant'}>
            <ArrowDownUp size={16} aria-hidden="true" /><span>{sort.direction === 'ascending' ? 'Croissant' : 'Décroissant'}</span>
          </Button>
        </div>
      </div>
      {result.status === 'loading' && <div className="panel-padding"><Loading text="Chargement des documents…" /></div>}
      {result.status === 'error' && <div className="panel-padding"><ApiFailure error={result.error} retry={retry} /></div>}
      {loaded && (filtered.length ?
        <DataTable rows={filtered.slice((visiblePage - 1) * pageSize, visiblePage * pageSize)} columns={columns} label="Mes documents PDF" />
        : <ContentState icon={documents.length ? SearchX : FileText} title={documents.length ? 'Aucun résultat' : 'Aucun document'}
          action={documents.length ? <Button variant="secondary" onClick={() => { setQuery(''); setStatus('all'); setPage(1) }}>Réinitialiser les filtres</Button>
            : <LinkButton to="/documents/importer">Importer un PDF</LinkButton>}>
          {documents.length ? 'Essayez un autre nom ou modifiez le statut recherché.' : 'Importez un PDF pour commencer.'}
        </ContentState>)}
      {loaded && <Pagination count={filtered.length} page={visiblePage} pageSize={pageSize} onChange={setPage} />}
    </Card>
    {!preview && identity?.role === 'ADMIN' && <Card title="Ouvrir un document par son UUID">
      <form method="post" className="form-stack" onSubmit={(event) => {
        event.preventDefault()
        const id = String(new FormData(event.currentTarget).get('document')).trim()
        if (uuidPattern.test(id)) navigate(documentLink(id))
      }}>
        <Field label="UUID du document" id="admin-document-id">
          <input id="admin-document-id" className="control" name="document" pattern={uuidPattern.source} required />
        </Field>
        <div><Button type="submit" variant="secondary">Ouvrir le document</Button></div>
      </form>
    </Card>}
    {identity?.role === 'EMETTEUR' && <div className="workspace-banner documents-banner">
      <div className="banner-icon"><ShieldCheck size={22} aria-hidden="true" /></div>
      <div><h2>Une empreinte par version</h2><p>Retrouvez les empreintes SHA-256 d’origine et de la version protégée dans chaque fiche.</p></div>
      <LinkButton to="/verification">Vérifier un PDF</LinkButton>
    </div>}
  </>
}

export function ImportDocumentPage() {
  const { preview } = useWorkspace()
  const navigate = useNavigate()
  return <>
    <PageHeading title="Importer un PDF" description="Sélectionnez le document à ajouter à votre espace." parents={[documentsParent]} />
    <PdfSubmission title="Fichier à importer" description="Les contrôles de sélection portent sur la taille et la signature PDF."
      notice="Dans l’aperçu, le fichier est contrôlé localement." action="Téléverser le PDF" backTo="/documents"
      onUpload={preview ? undefined : async (file, signal, progress) => {
        const uploaded = await uploadDocument(file, signal, progress)
        if (!signal.aborted) navigate(documentLink(uploaded.id), { replace: true, state: { importedId: uploaded.id } })
      }}
      guidance={<ul className="guidance-list"><li>Le dépôt accepte un fichier de 20 Mio maximum.</li><li>Le serveur valide le PDF et calcule son empreinte SHA-256.</li><li>La protection stéganographique est appliquée automatiquement lors de l’import.</li></ul>} />
  </>
}

export function DocumentDetailsPage() {
  const { id } = useParams()
  return <DocumentDetails key={id} id={id} />
}

function DocumentDetails({ id }: { id: string | undefined }) {
  const { data, identity, preview } = useWorkspace()
  const { state } = useLocation()
  const navigate = useNavigate()
  const { result, retry } = useDocument(preview ? undefined : id)
  const parent = documentsParent
  const document = preview ? data?.documents.find((row) => row.id === id) : result.status === 'ready' ? result.data : undefined
  if (result.status === 'loading') return <><PageHeading title="Détails du document" parents={[parent]} /><Skeleton /></>
  if (result.status === 'error' && result.error.status !== 403 && result.error.status !== 404) return <>
    <PageHeading title="Détails du document" parents={[parent]} />
    <Card><ApiFailure error={result.error} retry={retry} /></Card>
  </>
  if (!document) return <>
    <PageHeading title="Détails du document" parents={[parent]} />
    <ContentState title="Document indisponible" action={<LinkButton to={parent.to}>Retour · {parent.label}</LinkButton>}>
      Ce document est introuvable ou votre accès n’est pas disponible.
    </ContentState>
  </>
  return <>
    <PageHeading title={document.name || 'Document sans nom'} description={document.category} parents={[parent]}
      actions={<>
        <LinkButton to={documentLink(document.id) + '/protection'} icon={<ShieldCheck size={17} aria-hidden="true" />}>Protection du document</LinkButton>
        {document.protectedHash && <LinkButton to={'/distributions/nouvelle?document=' + encodeURIComponent(document.id)}
          variant="primary" icon={<Send size={17} aria-hidden="true" />}>Préparer une distribution</LinkButton>}
      </>} />
    {!preview && (state as { importedId?: string } | null)?.importedId === document.id && <Notice tone="success" title="Import confirmé">
      Le serveur a enregistré le PDF et créé sa version protégée.
    </Notice>}
    <div className="split-layout">
      <Card title="Empreintes SHA-256" description="Chaque empreinte correspond à une version du fichier.">
        <dl className="identifier-list">
          <Identifier label="PDF original" value={document.originalHash} />
          <Identifier label="Version protégée" value={document.protectedHash} />
        </dl>
        {!document.protectedHash && <Notice title="Empreinte d’origine enregistrée">Cette référence seule ne permet pas de déclarer un PDF intègre.</Notice>}
      </Card>
      <Card title="Informations du document">
        <dl className="details-list">
          <div><dt>État</dt><dd><DocumentBadge status={document.status} /></dd></div>
          <div><dt>Date d’import</dt><dd>{formatDate(document.date)}</dd></div>
          <div><dt>Taille de l’original</dt><dd>{formatSize(document.size)}</dd></div>
          <Identifier label="UUID de l’enregistrement" value={document.id} />
          {preview && <Identifier label="UUID stéganographique" value={document.embeddedId} />}
          {document.techniques && <div><dt>Techniques de protection</dt><dd>{document.techniques.join(' · ')}</dd></div>}
        </dl>
      </Card>
    </div>
    {!preview && <Card title="Actions sur le document" className="form-stack">
      <LinkButton to={'/verification?document=' + document.id}>Historique des vérifications</LinkButton>
      {document.protectedHash && <PdfDownload label="Télécharger la version protégée" filename={document.name}
        load={(signal) => downloadProtected(document.id, signal)} />}
      {identity?.role === 'ADMIN' && <ConfirmedAction label="Supprimer le document" title="Supprimer ce document ?"
        operation={async (signal) => { await deleteDocument(document.id, signal); navigate('/documents', { replace: true }) }}>
        Le serveur supprime les fichiers et révoque les distributions. Cette action est définitive.
      </ConfirmedAction>}
    </Card>}
  </>
}
