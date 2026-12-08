import { FileCheck2, Fingerprint, ShieldCheck } from 'lucide-react'
import { useParams } from 'react-router-dom'
import { useWorkspace } from '../../app/workspace'
import { DocumentBadge, Identifier } from '../../components/ui/DocumentUI'
import { Button, Card, ContentState, LinkButton, PageHeading, Unavailable } from '../../components/ui/Primitives'

export function ProtectionPage() {
  const { data } = useWorkspace()
  const { id } = useParams()
  const document = data?.documents.find((row) => row.id === id)
  const parents = [{ to: '/documents', label: 'Mes documents' }]
  if (!document) return <><PageHeading title="Protection du document" parents={parents} />
    <ContentState title="Document indisponible" action={<LinkButton to="/documents">Revenir à mes documents</LinkButton>} /></>

  return <>
    <PageHeading title="Protection du document" description={document.name}
      parents={[...parents, { to: '/documents/' + document.id, label: 'Détails' }]}
      actions={<DocumentBadge status={document.status} />} />
    <div className="split-layout">
      <Card title="Étapes de protection" description="Les statuts du moteur seront affichés à mesure que le traitement avance.">
        <ol className="timeline">
          <li><span><FileCheck2 size={19} aria-hidden="true" /></span><div><strong>Original enregistré</strong><p>La référence SHA-256 de l’original est associée à l’import.</p></div></li>
          <li><span><Fingerprint size={19} aria-hidden="true" /></span><div><strong>UUID stéganographique</strong><p>Insertion de l’identifiant dans le fichier PDF.</p></div></li>
          <li><span><ShieldCheck size={19} aria-hidden="true" /></span><div><strong>Version protégée</strong><p>Enregistrement de l’empreinte de la version produite.</p></div></li>
        </ol>
        <Unavailable>Dans le parcours cible, le moteur déclenche la protection à l’import. Le suivi de ce traitement nécessite son API.</Unavailable>
        <div className="form-actions"><Button disabled>Actualiser le suivi</Button></div>
      </Card>
      <Card title="Références par version">
        <dl className="identifier-list">
          <Identifier label="SHA-256 original" value={document.originalHash} />
          <Identifier label="SHA-256 protégé" value={document.protectedHash} />
          <Identifier label="UUID stéganographique" value={document.embeddedId} />
        </dl>
      </Card>
    </div>
  </>
}
