import { useRef, useState } from 'react'
import { BrowserRouter } from 'react-router-dom'
import { AppRoutes } from './app/router'
import { useSessionLifecycle } from './app/useSessionLifecycle'
import { WorkspaceProvider } from './app/workspace'
import { ApiFailure } from './components/feedback/ApiFailure'
import { Button, Dialog, Loading, Notice, Skeleton } from './components/ui/Primitives'
import { beginOperation } from './pwa/activity'
import { PwaStatus } from './pwa/PwaStatus'
import { apiErrorMessage, normalizeApiError, type ApiError } from './services/apiError'
import { retryDelayed, useRetryDelay } from './services/useRetryDelay'
import { logout, restoreSession } from './services/authApi'
import { announceSessionChange } from './services/sessionSync'
import { useAuthStore } from './store/authStore'
import type { Identity } from './types/workspace'

function App() {
  const { session, sessionEnd, initializing, initializationError, generation } = useAuthStore()
  const restore = useSessionLifecycle()
  const signingOut = useRef(false)
  const [logoutState, setLogoutState] = useState<{ generation: number; error?: ApiError } | null>(null)
  const logoutAttempt = logoutState?.generation === generation ? logoutState : null
  const delayingLogout = useRetryDelay(logoutAttempt?.error)

  const identity: Identity | null = session
    ? { email: session.user.email, name: session.user.email, role: session.user.role }
    : null

  async function signOut() {
    const state = useAuthStore.getState()
    if (!state.session || signingOut.current || retryDelayed(logoutAttempt?.error)) return
    const finish = beginOperation()
    if (!finish) return
    signingOut.current = true
    setLogoutState({ generation: state.generation })
    try {
      try {
        await logout(state.requests.signal)
      } catch (cause) {
        if (normalizeApiError(cause).status !== 401) throw cause
        if (await restoreSession(state.requests.signal)) throw cause
      }
      if (state.requests.signal.aborted) return
      state.endSession('logout')
      announceSessionChange()
    } catch (cause) {
      if (!state.requests.signal.aborted) setLogoutState({ generation: state.generation, error: normalizeApiError(cause) })
    } finally {
      signingOut.current = false
      if (useAuthStore.getState().generation !== state.generation) setLogoutState(null)
      finish()
    }
  }

  return <WorkspaceProvider value={{ identity, sessionEnd, data: null, signOut: () => void signOut() }}>
    <PwaStatus />
    {initializing || initializationError
      ? <main className="auth-form-wrap" aria-label="Session SecureProof">
        {initializationError ? <ApiFailure error={initializationError} retry={restore} /> : <Skeleton />}
      </main>
      : <BrowserRouter><AppRoutes key={generation} /></BrowserRouter>}
    {logoutAttempt && session && <Dialog title={logoutAttempt.error ? 'Déconnexion non confirmée' : 'Déconnexion en cours'}
      onClose={() => { if (logoutAttempt.error) setLogoutState(null) }}
      footer={logoutAttempt.error && <Button disabled={delayingLogout} onClick={() => void signOut()}>Réessayer la déconnexion</Button>}>
      {logoutAttempt.error ? <Notice tone="error">{apiErrorMessage(logoutAttempt.error)} La session peut être encore active.</Notice>
        : <Loading text="Confirmation du serveur en attente…" />}
    </Dialog>}
  </WorkspaceProvider>
}

export default App
