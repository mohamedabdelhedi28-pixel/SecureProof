import { BrowserRouter } from 'react-router-dom'
import { AppRoutes } from './app/router'
import { useSessionLifecycle } from './app/useSessionLifecycle'
import { WorkspaceProvider } from './app/workspace'
import { PwaStatus } from './pwa/PwaStatus'
import { useAuthStore } from './store/authStore'

function App() {
  const session = useAuthStore((state) => state.session)
  const sessionEnd = useAuthStore((state) => state.sessionEnd)
  const endSession = useAuthStore((state) => state.endSession)
  useSessionLifecycle(session?.id)

  return <WorkspaceProvider value={{ identity: session?.identity ?? null, sessionEnd, data: null, signOut: endSession }}>
    <PwaStatus />
    <BrowserRouter><AppRoutes key={session?.id ?? 'public'} /></BrowserRouter>
  </WorkspaceProvider>
}

export default App
