import { Download, FolderDown, LockKeyhole } from 'lucide-react'
import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { useWorkspace } from '../../app/workspace'
import { DataTable, SearchField, type Column } from '../../components/ui/DataTable'
import { DetailLink, FileName, Identifier } from '../../components/ui/DocumentUI'
import { Badge, Button, Card, ContentState, LinkButton, Notice, PageHeading, Unavailable } from '../../components/ui/Primitives'
import type { AssignedCopy } from '../../types/workspace'
import { formatDate, formatSize, searchText } from '../../utils/format'

function CopyStatus({ status }: { status: AssignedCopy['status'] }) {
  return <Badge tone={status === 'active' ? 'success' : 'danger'}>{status === 'active' ? 'Accès disponible' : 'Accès révoqué'}</Badge>
}

export function CopiesPage() {
  const { data } = useWorkspace()
  const [query, setQuery] = useState('')
  const rows = (data?.copies ?? []).filter((row) => searchText(row.name).includes(searchText(query.trim())))
  const columns: Column<AssignedCopy>[] = [
    { id: 'file', label: 'Copie attribuée', cell: (row) => <FileName name={row.name} secondary={row.sender} to={'/copies/' + row.id} /> },
    { id: 'date', label: 'Date d’attribution', cell: (row) => formatDate(row.date) },
    { id: 'size', label: 'Taille', cell: (row) => formatSize(row.size) },
    { id: 'status', label: 'Accès', cell: (row) => <CopyStatus status={row.status} /> },
    { id: 'actions', label: 'Actions', cell: (row) => <DetailLink to={'/copies/' + row.id} label={'Ouvrir ' + row.name} /> },
  ]

  return <>
    <PageHeading title="Mes copies" description="Consultez les copies qui vous ont été attribuées et leur état d’accès." />
    <Card className="table-card">
      <div className="table-toolbar"><SearchField label="Rechercher une copie" value={query} onChange={setQuery} /></div>
      {!data ? <div className="panel-padding"><Unavailable>Le service des copies attribuées est indisponible.</Unavailable></div>
        : rows.length > 0 ? <DataTable rows={rows} columns={columns} label="Mes copies attribuées" />
        : <ContentState icon={FolderDown} title="Aucune copie trouvée">Les copies attribuées apparaissent dans cette liste.</ContentState>}
    </Card>
  </>
}

export function CopyDetailsPage() {
  const { data } = useWorkspace()
  const { id } = useParams()
  const copy = data?.copies.find((row) => row.id === id)
  const parents = [{ label: 'Mes copies', to: '/copies' }]
  if (!copy) return <>
    <PageHeading title="Copie indisponible" parents={parents} />
    <ContentState icon={LockKeyhole} title="Cette copie est indisponible" action={<LinkButton to="/copies">Revenir à mes copies</LinkButton>}>
      La copie est introuvable ou l’accès a été retiré.
    </ContentState>
  </>
  return <>
    <PageHeading title={copy.name} description="Copie attribuée à votre compte" parents={parents}
      actions={<Button disabled icon={<Download size={17} aria-hidden="true" />}>Télécharger le PDF</Button>} />
    {copy.status === 'revoked' ? <Notice tone="warning" title="Accès révoqué">L’émetteur a retiré les futurs accès à cette copie dans cet exemple.</Notice>
      : <Unavailable>Le téléchargement sera possible lorsque le serveur aura vérifié l’attribution et l’état de l’accès.</Unavailable>}
    <Card title="Informations de la copie">
      <dl className="overview-details">
        <div><dt>Émetteur</dt><dd>{copy.sender}</dd></div>
        <div><dt>Attribuée le</dt><dd>{formatDate(copy.date)}</dd></div>
        <div><dt>Taille</dt><dd>{formatSize(copy.size)}</dd></div>
        <div><dt>Accès</dt><dd><CopyStatus status={copy.status} /></dd></div>
      </dl>
      {copy.status === 'active' && <dl className="identifier-list"><Identifier label="SHA-256 de la copie finale" value={copy.hash} /></dl>}
    </Card>
  </>
}
