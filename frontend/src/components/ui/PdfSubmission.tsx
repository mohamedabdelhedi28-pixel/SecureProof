import { FileCheck2, ShieldCheck } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { useWorkspace } from '../../app/workspace'
import { beginOperation, useUpdateActivity } from '../../pwa/activity'
import { useOnline } from '../../pwa/connectivity'
import { apiErrorMessage, normalizeApiError, type ApiError } from '../../services/apiError'
import { retryDelayed, useRetryDelay } from '../../services/useRetryDelay'
import { PdfPicker } from './DocumentUI'
import { Button, Card, LinkButton, Loading, Notice, Unavailable } from './Primitives'

export function PdfSubmission({ title, description, notice, action, backTo, guidance, onUpload, fields, historyLabel = 'Consulter mes documents' }: {
  title: string; description: string; notice: string; action: string; backTo: string; guidance: ReactNode
  fields?: ReactNode; historyLabel?: string
  onUpload?: (file: File, signal: AbortSignal, progress: (value: number) => void) => Promise<void>
}) {
  const { preview } = useWorkspace()
  const online = useOnline()
  const updating = useUpdateActivity((state) => state.applying)
  const request = useRef<AbortController | null>(null)
  const [file, setFile] = useState<File | null>(null)
  const [reviewed, setReviewed] = useState(false)
  const [pending, setPending] = useState(false)
  const [progress, setProgress] = useState<number | null>(null)
  const [error, setError] = useState<ApiError | null>(null)
  const delayed = useRetryDelay(error)
  const [uncertain, setUncertain] = useState(false)

  useEffect(() => () => request.current?.abort(), [])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!onUpload || !file || request.current || uncertain || retryDelayed(error) || !navigator.onLine) return
    const finish = beginOperation()
    if (!finish) return
    const controller = new AbortController()
    request.current = controller
    setPending(true)
    setProgress(null)
    setError(null)
    try {
      await onUpload(file, controller.signal, (value) => {
        if (!controller.signal.aborted) setProgress(value)
      })
    } catch (cause) {
      if (controller.signal.aborted) return
      const issue = normalizeApiError(cause)
      setError(issue)
      setUncertain(issue.kind === 'network' || issue.kind === 'timeout' || issue.kind === 'protocol' ||
        (issue.status !== 503 && (issue.status ?? 0) >= 500))
    } finally {
      finish()
      if (request.current === controller) request.current = null
      if (!controller.signal.aborted) setPending(false)
    }
  }

  function cancel() {
    request.current?.abort()
    request.current = null
    setPending(false)
    setError(null)
    setUncertain(true)
  }

  return <div className="split-layout">
    <Card title={title} description={description}>
      <form method="post" className="form-stack" onSubmit={(event) => void submit(event)} aria-busy={pending}>
        {fields && <fieldset disabled={pending}>{fields}</fieldset>}
        <PdfPicker onFile={(next) => { setFile(next); setReviewed(false); if (!retryDelayed(error)) setError(null) }} disabled={pending} />
        {!onUpload && <Unavailable>{notice}</Unavailable>}
        {reviewed && <Notice tone="success" title="Contrôle local terminé">
          La taille et la signature du fichier sont conformes aux contrôles de sélection. Aucun fichier n’a été envoyé.
          Le contrôle de la structure et du contenu appartient au serveur.
        </Notice>}
        {pending && (progress === null || progress >= 100 ? <Loading text="Traitement en cours. Réponse du serveur en attente…" />
          : <label className="upload-progress">Envoi du fichier · {progress} %<progress value={progress} max={100} /></label>)}
        {error && <Notice tone="error">{apiErrorMessage(error, 'upload')}</Notice>}
        {uncertain && <Notice tone="warning" title="Traitement non confirmé">
          Vérifiez les résultats disponibles avant de soumettre le fichier de nouveau.
        </Notice>}
        <div className="form-actions">
          {!pending && <LinkButton to={backTo}>{uncertain ? historyLabel : 'Retour'}</LinkButton>}
          {preview && <Button variant="secondary" icon={<FileCheck2 size={17} aria-hidden="true" />} disabled={!file || reviewed}
            onClick={() => setReviewed(true)}>Contrôler localement</Button>}
          {pending && <Button variant="secondary" onClick={cancel}>Annuler l’envoi</Button>}
          <Button type="submit" disabled={!onUpload || !file || pending || uncertain || delayed || !online || updating}>{action}</Button>
        </div>
      </form>
    </Card>
    <Card title="À savoir" className="guidance-card" actions={<ShieldCheck size={20} aria-hidden="true" />}>{guidance}</Card>
  </div>
}
