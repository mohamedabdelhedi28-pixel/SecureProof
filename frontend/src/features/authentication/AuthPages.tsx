import { ArrowRight, Clock3, Eye, EyeOff, FlaskConical, LockKeyhole, MapPinOff } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useWorkspace } from '../../app/workspace'
import { Button, ContentState, Field, LinkButton, Loading, Notice } from '../../components/ui/Primitives'
import { beginOperation, useUpdateActivity } from '../../pwa/activity'
import { useOnline } from '../../pwa/connectivity'
import { authenticate } from '../../services/authApi'
import { announceSessionChange } from '../../services/sessionSync'
import { apiErrorMessage, normalizeApiError, type ApiError } from '../../services/apiError'
import { retryDelayed, useRetryDelay } from '../../services/useRetryDelay'
import { useAuthStore } from '../../store/authStore'
import type { Role } from '../../types/workspace'

export function AuthPage({ returnRoute }: { returnRoute: (role: Role, target: unknown) => string }) {
  const { identity, preview } = useWorkspace()
  const canPreview = import.meta.env.DEV && !!preview
  const online = useOnline()
  const updating = useUpdateActivity((state) => state.applying)
  const startSession = useAuthStore((state) => state.startSession)
  const { state } = useLocation()
  const navigate = useNavigate()
  const request = useRef<AbortController | null>(null)
  const [visible, setVisible] = useState(false)
  const [serverError, setServerError] = useState<ApiError | null>(null)
  const delayed = useRetryDelay(serverError)
  const [pending, setPending] = useState(false)

  useEffect(() => () => request.current?.abort(), [])

  const returnPath = (state as { returnPath?: unknown } | null)?.returnPath
  if (identity && !canPreview) return <Navigate to={returnRoute(identity.role, returnPath)} replace />

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (request.current || retryDelayed(serverError) || (!canPreview && !navigator.onLine)) return
    const fields = new FormData(event.currentTarget)
    setServerError(null)
    if (import.meta.env.DEV && preview) {
      preview.openWorkspace(undefined)
      navigate('/tableau-de-bord', { replace: true })
      return
    }

    const finish = beginOperation()
    if (!finish) return
    const controller = new AbortController()
    request.current = controller
    setPending(true)
    const password = event.currentTarget.elements.namedItem('password')
    if (password instanceof HTMLInputElement) password.value = ''
    try {
      const session = await authenticate({
        email: String(fields.get('email')).trim(),
        password: String(fields.get('password')),
      }, controller.signal)
      if (controller.signal.aborted) return
      startSession(session)
      announceSessionChange()
      const destination = returnRoute(session.user.role, returnPath)
      navigate(destination, { replace: true })
    } catch (cause) {
      if (!controller.signal.aborted) setServerError(normalizeApiError(cause))
    } finally {
      finish()
      if (request.current === controller) request.current = null
      if (!controller.signal.aborted) setPending(false)
    }
  }

  return <div className="auth-form-wrap">
    <div className="auth-heading">
      <h1>Connexion</h1>
      <p>{"Accédez à votre espace de travail SecureProof."}</p>
    </div>
    {canPreview && <Notice title="Aperçu de développement">Utilisez uniquement des identifiants fictifs. Les champs restent dans ce formulaire.</Notice>}
    {serverError && <Notice tone="error">{apiErrorMessage(serverError, 'login')}</Notice>}
    <form method="post" className="form-stack" onSubmit={(event) => void submit(event)} aria-busy={pending}>
      <Field label={"Adresse e-mail"} id="email">
        <input className="control" type="email" id="email" name="email" autoComplete="email" placeholder="nom@exemple.fr" readOnly={pending} required />
      </Field>
      <Field label={"Mot de passe"} id="password">
        <div className="password-control">
          <input className="control" type={visible ? 'text' : 'password'} id="password" name="password"
            autoComplete="current-password" placeholder={"Saisissez votre mot de passe"} readOnly={pending} required />
          <Button variant="ghost" className="icon-button" aria-label={visible ? 'Masquer le mot de passe' : 'Afficher le mot de passe'}
            aria-pressed={visible} onClick={() => setVisible(!visible)}>
            {visible ? <EyeOff size={18} aria-hidden="true" /> : <Eye size={18} aria-hidden="true" />}
          </Button>
        </div>
      </Field>
      <Button type="submit" className="auth-submit" icon={pending ? undefined : <ArrowRight size={17} aria-hidden="true" />}
        disabled={pending || delayed || (!canPreview && (!online || updating))}>
        {pending ? <Loading text="Connexion…" /> : canPreview ? 'Ouvrir l’espace de démonstration' : 'Se connecter'}
      </Button>
    </form>
    <p className="auth-switch">{"Votre compte est créé par l'administrateur de la plateforme."}</p>
    {import.meta.env.DEV && !preview && <a className="preview-entry" href="/atelier.html"><FlaskConical size={17} aria-hidden="true" />{"Ouvrir l'aperçu de développement"}<ArrowRight size={16} aria-hidden="true" /></a>}
  </div>
}

export function AccessDeniedPage() {
  const { identity } = useWorkspace()
  return <ContentState topLevel icon={LockKeyhole} title={"Accès refusé"}
    action={<LinkButton to={identity ? '/tableau-de-bord' : '/connexion'}>{identity ? 'Revenir au tableau de bord' : 'Revenir à la connexion'}</LinkButton>}>
    {"Votre rôle ne vous donne pas accès à cette page."}
  </ContentState>
}

export function SessionExpiredPage() {
  const { state } = useLocation()
  return <ContentState topLevel icon={Clock3} title={"Session expirée"}
    action={<Link className="button button-secondary" to="/connexion" state={state}>Revenir à la connexion</Link>}>
    {"Connectez-vous de nouveau pour accéder à votre espace de travail."}
  </ContentState>
}

export function NotFoundPage() {
  const { identity } = useWorkspace()
  return <ContentState topLevel icon={MapPinOff} title="Page introuvable"
    action={<LinkButton to={identity ? '/tableau-de-bord' : '/connexion'}>{"Retour à l'accueil"}</LinkButton>}>
    {"Cette page est indisponible ou son adresse a changé."}
  </ContentState>
}
