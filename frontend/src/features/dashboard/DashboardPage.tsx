import { ArrowRight, ClipboardList, FileCheck2, Files, FileSearch, FolderDown, Send, ShieldCheck, Users } from 'lucide-react'
import { Link } from 'react-router-dom'
import { navigationFor } from '../../app/policy'
import { useWorkspace } from '../../app/workspace'
import { ApiFailure } from '../../components/feedback/ApiFailure'
import { MetricGrid, type Metric } from '../../components/ui/MetricGrid'
import { Card, LinkButton, Loading, PageHeading, Unavailable } from '../../components/ui/Primitives'
import type { Role, WorkspaceData } from '../../types/workspace'
import { useDocuments } from '../documents/useDocuments'

const roleContent: Record<Role, { description: string; feature: string; detail: string }> = {
  EMETTEUR: {
    description: 'Retrouvez vos documents et suivez les copies distribuées.',
    feature: 'Préparer une distribution',
    detail: 'Importez un document, consultez sa version protégée puis sélectionnez les destinataires de la copie.',
  },
  DESTINATAIRE: {
    description: 'Consultez les PDF qui vous ont été attribués.',
    feature: 'Accéder à une copie',
    detail: 'Retrouvez les copies associées à votre compte et vérifiez la disponibilité de leur accès.',
  },
  ANALYSTE: {
    description: 'Suivez les PDF suspects soumis et consultez les rapports disponibles.',
    feature: 'Examiner un document suspect',
    detail: 'Les résultats d’intégrité et d’attribution sont présentés séparément dans chaque investigation.',
  },
  ADMIN: {
    description: 'Gérez les comptes et consultez les événements d’audit.',
    feature: 'Piloter les accès',
    detail: 'Retrouvez les comptes, leurs rôles et les événements liés aux opérations sensibles.',
  },
  SUBMITTER: {
    description: 'Accédez à vos documents et à leurs empreintes enregistrées.',
    feature: 'Importer un PDF',
    detail: 'La fiche du document présente son empreinte SHA-256 d’origine.',
  },
  VERIFIER: {
    description: 'Consultez les fonctionnalités accessibles à votre rôle.',
    feature: 'Accès aux fiches autorisées',
    detail: 'Vous pouvez ouvrir un lien vers une fiche selon vos droits. Le service de vérification d’un PDF reste indisponible.',
  },
}

function dashboardMetrics(role: Role, data: WorkspaceData | null, ownDocumentCount: number | null): Metric[] {
  switch (role) {
    case 'EMETTEUR': return [
      { label: 'Documents importés', value: data?.documents.length ?? null, icon: Files },
      { label: 'Versions protégées', value: data?.documents.filter((doc) => doc.protectedHash).length ?? null, icon: ShieldCheck, tone: 'emerald' },
      { label: 'Distributions actives', value: data?.distributions.filter((row) => row.status === 'active').length ?? null, icon: Send, tone: 'slate' },
    ]
    case 'DESTINATAIRE': return [
      { label: 'Copies attribuées', value: data?.copies.length ?? null, icon: FolderDown },
      { label: 'Accès disponibles', value: data?.copies.filter((copy) => copy.status === 'active').length ?? null, icon: ShieldCheck, tone: 'emerald' },
      { label: 'Accès révoqués', value: data?.copies.filter((copy) => copy.status === 'revoked').length ?? null, icon: Files, tone: 'slate' },
    ]
    case 'ANALYSTE': return [
      { label: 'Investigations', value: data?.investigations.length ?? null, icon: FileSearch },
      { label: 'Rapports disponibles', value: data?.investigations.filter((row) => row.reportHash).length ?? null, icon: FileCheck2, tone: 'emerald' },
      { label: 'Attributions non concluantes', value: data?.investigations.filter((row) => row.attribution === 'inconclusive').length ?? null, icon: ClipboardList, tone: 'slate' },
    ]
    case 'ADMIN': return [
      ...(!data ? [{ label: 'Documents importés', value: ownDocumentCount, icon: Files }] : []),
      { label: 'Comptes actifs', value: data?.accounts.filter((row) => row.status === 'active').length ?? null, icon: Users },
      { label: 'Comptes désactivés', value: data?.accounts.filter((row) => row.status === 'inactive').length ?? null, icon: ShieldCheck, tone: 'slate' },
      { label: 'Événements d’audit', value: data?.audit.length ?? null, icon: ClipboardList, tone: 'emerald' },
    ]
    case 'SUBMITTER': return [{ label: 'Documents importés', value: ownDocumentCount, icon: Files }]
    case 'VERIFIER': return []
  }
}

export default function DashboardPage() {
  const { identity, data, preview } = useWorkspace()
  const { result, retry } = useDocuments(!preview && (identity?.role === 'ADMIN' || identity?.role === 'SUBMITTER'))
  if (!identity) return null
  const content = roleContent[identity.role]
  const metrics = dashboardMetrics(identity.role, data, result.status === 'ready' ? result.data.length : null)
  const links = navigationFor(identity.role, !!preview).filter((link) => link.to !== '/tableau-de-bord')
  const entry = links[0]

  return <>
    <PageHeading title="Tableau de bord" description={content.description} />
    {metrics.length > 0 && <MetricGrid metrics={metrics} />}
    <div className="workspace-banner dashboard-banner">
      <div className="banner-icon"><ShieldCheck size={27} strokeWidth={1.7} aria-hidden="true" /></div>
      <div><h2>{content.feature}</h2><p>{content.detail}</p></div>
      {entry && <LinkButton to={entry.to} icon={<ArrowRight size={16} aria-hidden="true" />}>{entry.label}</LinkButton>}
    </div>
    {result.status === 'loading' && <Loading text="Chargement des documents…" />}
    {result.status === 'error' && <ApiFailure error={result.error} retry={retry} />}
    {!preview && identity.role === 'ADMIN' && <Unavailable>Les indicateurs de comptes et d’audit nécessitent leurs services dédiés.</Unavailable>}
    {links.length > 0 && <Card title="Raccourcis" className="shortcuts-card">
      <ul className="shortcut-list">{links.map(({ to, label, icon: Icon }) => <li key={to}>
        <Link to={to}><span className="shortcut-icon"><Icon size={19} aria-hidden="true" /></span>{label}
          <ArrowRight size={16} className="shortcut-arrow" aria-hidden="true" /></Link>
      </li>)}</ul>
    </Card>}
  </>
}
