import { BrowserRouter } from 'react-router-dom'
import { AppRoutes } from './app/router'
import { useSessionLifecycle } from './app/useSessionLifecycle'
import { WorkspaceProvider } from './app/workspace'
import { PwaStatus } from './pwa/PwaStatus'
import { useAuthStore } from './store/authStore'
import type { Identity } from './types/workspace'

function App() {
  const session = useAuthStore((state) => state.session)
  const sessionEnd = useAuthStore((state) => state.sessionEnd)
  const endSession = useAuthStore((state) => state.endSession)
  useSessionLifecycle()

  const identity: Identity | null = session
    ? { email: session.user.email, name: session.user.email, role: session.user.role }
    : null

  return <WorkspaceProvider value={{ identity, sessionEnd, data: null, signOut: endSession }}>
    <PwaStatus />
    <BrowserRouter><AppRoutes key={session?.user.id ?? 'public'} /></BrowserRouter>
  </WorkspaceProvider>
}

export default App
