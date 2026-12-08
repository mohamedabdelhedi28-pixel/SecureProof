import { Badge, Card, PageHeading, Unavailable } from '../../components/ui/Primitives'
import { integrityVerdicts } from '../../components/ui/DocumentUI'
import { PdfSubmission } from '../../components/ui/PdfSubmission'

const explanations = {
  intact: 'La référence et l’empreinte calculée correspondent.',
  modified: 'L’empreinte calculée diffère de la référence.',
  unknown: 'L’identifiant extrait n’a pas de référence connue.',
  unextractable: 'Aucun identifiant exploitable n’a été extrait.',
}

export function VerificationPage() {
  return <>
    <PageHeading title="Vérification d’intégrité" description="Comparez un fichier PDF à sa version de référence." />
    <PdfSubmission title="PDF à vérifier" description="Sélectionnez la version exacte du fichier que vous souhaitez vérifier."
      notice="La comparaison avec une référence et le verdict nécessitent le moteur de vérification."
      action="Vérifier le PDF" backTo="/documents"
      guidance={<ul className="verdict-guide">{Object.entries(integrityVerdicts).map(([key, verdict]) =>
        <li key={key}><Badge tone={verdict.tone}>{verdict.label}</Badge><p>{explanations[key as keyof typeof explanations]}</p></li>)}</ul>} />
    <Card title="Historique des vérifications">
      <Unavailable>L’historique nécessite des vérifications enregistrées par le serveur.</Unavailable>
    </Card>
  </>
}
