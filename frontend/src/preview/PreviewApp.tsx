import { useState } from 'react'
import { HashRouter } from 'react-router-dom'
import { AppRoutes } from '../app/router'
import { WorkspaceProvider } from '../app/workspace'
import type { TargetRole } from '../types/workspace'
import { previewData, previewIdentities } from './fixtures'

export function PreviewApp() {
  const [role, setRole] = useState<TargetRole>('EMETTEUR')
  const [active, setActive] = useState(true)

  return <WorkspaceProvider value={{
    identity: active ? previewIdentities[role] : null,
    data: active ? previewData : null,
    preview: {
      changeRole: setRole,
      openWorkspace: (nextRole) => { if (nextRole) setRole(nextRole); setActive(true) },
    },
    signOut: () => setActive(false),
  }}>
    <HashRouter><AppRoutes /></HashRouter>
  </WorkspaceProvider>
}
