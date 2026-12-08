import { Download } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { ApiFailure } from '../../components/feedback/ApiFailure'
import { Button, Card, ContentState, Dialog, Field, Notice, Skeleton } from '../../components/ui/Primitives'
import { beginOperation, useUpdateActivity } from '../../pwa/activity'
import { useOnline } from '../../pwa/connectivity'
import { ApiError, apiErrorMessage, isReauthentication, normalizeApiError } from '../../services/apiError'
import { authenticate } from '../../services/authApi'
import { announceSessionChange } from '../../services/sessionSync'
import { retryDelayed, useRetryDelay } from '../../services/useRetryDelay'
import { useAuthStore } from '../../store/authStore'

type Operation = (signal: AbortSignal) => Promise<void>

export function useOperation() {
  const [error, setError] = useState<ApiError | null>(null)
  const delayed = useRetryDelay(error)
  const [running, setRunning] = useState(false)
  const [confirmed, setConfirmed] = useState<Operation | null>(null)
  const request = useRef<AbortController>()
  const online = useOnline()
  const updating = useUpdateActivity((state) => state.applying)
  useEffect(() => () => request.current?.abort(), [])

  async function run(operation: Operation, allowReauthentication = false) {
    if (request.current || retryDelayed(error) || !navigator.onLine) return
    const finish = beginOperation()
    if (!finish) return
    const controller = new AbortController()
    request.current = controller
    setError(null)
    setRunning(true)
    try {
      await operation(controller.signal)
    } catch (cause) {
      if (controller.signal.aborted) return
      const issue = normalizeApiError(cause)
      if (allowReauthentication && isReauthentication(issue)) setConfirmed(() => operation)
      else if (issue.kind !== 'canceled') setError(issue)
    } finally {
      request.current = undefined
      finish()
      if (!controller.signal.aborted) setRunning(false)
    }
  }

  const reauthentication = confirmed && <Reauthentication onClose={() => setConfirmed(null)} onConfirmed={async () => {
    setConfirmed(null)
    await run(confirmed)
  }} />
  return { run, error, running, blocked: running || delayed || !online || updating, reauthentication }
}

function Reauthentication({ onClose, onConfirmed }: { onClose: () => void; onConfirmed: () => Promise<void> }) {
  const request = useRef<AbortController>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<ApiError | null>(null)
  const delayed = useRetryDelay(error)
  const online = useOnline()
  const update = useUpdateActivity((state) => state.applying)
  useEffect(() => () => request.current?.abort(), [])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const state = useAuthStore.getState()
    const previous = state.session
    if (!previous || request.current || retryDelayed(error) || !navigator.onLine) return
    const finish = beginOperation()
    if (!finish) return
    const form = event.currentTarget
    const password = String(new FormData(form).get('password'))
    form.reset()
    const controller = new AbortController()
    request.current = controller
    const signal = AbortSignal.any([controller.signal, state.requests.signal])
    setBusy(true)
    setError(null)
    try {
      const session = await authenticate({ email: previous.user.email, password }, signal)
      if (signal.aborted) return
      if (session.user.id !== previous.user.id || session.user.role !== previous.user.role) {
        state.startSession(session)
        announceSessionChange()
        return
      }
      state.startSession(session, true)
      announceSessionChange()
      await onConfirmed()
    } catch (cause) {
      if (!signal.aborted) setError(normalizeApiError(cause))
    } finally {
      request.current = undefined
      finish()
      if (!controller.signal.aborted) setBusy(false)
    }
  }

  return <Dialog title="Connexion récente requise" onClose={() => { if (!busy) onClose() }}>
    <form method="post" className="form-stack" onSubmit={(event) => void submit(event)}>
      <p>Confirmez votre mot de passe pour poursuivre l’action que vous venez de confirmer.</p>
      {error && <Notice tone="error">{apiErrorMessage(error, 'login')}</Notice>}
      <Field label="Mot de passe" id="reauth-password">
        <input id="reauth-password" className="control" name="password" type="password" autoComplete="current-password" disabled={busy} required />
      </Field>
      <div className="form-actions">
        <Button variant="secondary" onClick={onClose} disabled={busy}>Annuler</Button>
        <Button type="submit" disabled={busy || delayed || !online || update}>{busy ? 'Confirmation…' : 'Confirmer et poursuivre'}</Button>
      </div>
    </form>
  </Dialog>
}

export function ActionError({ error }: { error: ApiError | null }) {
  return error && <Notice tone="error">{apiErrorMessage(error)}
    {['network', 'protocol', 'timeout'].includes(error.kind) && ' Vérifiez l’état dans la liste avant de relancer une opération.'}
  </Notice>
}

export function ConfirmedAction({ label, title, children, operation, reauthenticate = false }: {
  label: string; title: string; children: ReactNode; operation: Operation; reauthenticate?: boolean
}) {
  const [open, setOpen] = useState(false)
  const action = useOperation()
  return <>
    <Button variant="danger" onClick={() => setOpen(true)} disabled={action.blocked}>{action.running ? 'Traitement…' : label}</Button>
    <ActionError error={action.error} />
    {open && <Dialog title={title} onClose={() => setOpen(false)} footer={<>
      <Button variant="secondary" onClick={() => setOpen(false)}>Annuler</Button>
      <Button variant="danger" disabled={action.blocked} onClick={() => {
        setOpen(false)
        void action.run(operation, reauthenticate)
      }}>{label}</Button>
    </>}>{children}</Dialog>}
    {action.reauthentication}
  </>
}

export function PdfDownload({ label, filename, load, onGone }: {
  label: string; filename: string; load: (signal: AbortSignal) => Promise<Blob>; onGone?: () => void
}) {
  const action = useOperation()
  async function download(signal: AbortSignal) {
    const controller = useAuthStore.getState().requests
    try {
      const blob = await load(signal)
      if (signal.aborted || controller.signal.aborted) return
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      const safeName = filename.replace(/[\\/:*?"<>|\x00-\x1F\x7F\u202A-\u202E\u2066-\u2069]/g, '_').trim().slice(0, 180) || 'document'
      link.download = /\.pdf$/i.test(safeName) ? safeName : safeName + '.pdf'
      link.rel = 'noopener'
      try {
        document.body.appendChild(link)
        link.click()
      } finally {
        link.remove()
        window.setTimeout(() => URL.revokeObjectURL(url), 1000)
      }
    } catch (cause) {
      if (normalizeApiError(cause).status === 410 && onGone) onGone()
      else throw cause
    }
  }
  return <div className="form-stack">
    <Button variant="secondary" icon={<Download size={17} aria-hidden="true" />} disabled={action.blocked}
      onClick={() => void action.run(download)}>{action.running ? 'Téléchargement…' : label}</Button>
    <ActionError error={action.error} />
  </div>
}

export function QueryContent<T>({ query, children, idle }: {
  query: { result: { status: 'idle' | 'loading' } | { status: 'error'; error: ApiError } | { status: 'ready'; data: T }; retry: () => void }
  children: (data: T) => ReactNode
  idle?: ReactNode
}) {
  const { result, retry } = query
  const online = useOnline()
  if (result.status === 'ready') return <>{children(result.data)}</>
  if (result.status === 'error') return <Card><ApiFailure error={result.error} retry={retry} /></Card>
  if (result.status === 'loading') return <Skeleton />
  if (!online) return <ContentState title="Hors connexion">Rétablissez la connexion pour consulter ces données.</ContentState>
  return <>{idle}</>
}
