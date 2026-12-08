import { createContext, useContext, type ReactNode } from 'react'
import type { Identity, TargetRole, WorkspaceData } from '../types/workspace'

interface Workspace {
  identity: Identity | null
  sessionEnd?: 'expired' | 'logout' | null
  data: WorkspaceData | null
  preview?: {
    changeRole: (role: TargetRole) => void
    openWorkspace: (role?: TargetRole) => void
  }
  signOut: () => void
}

const Context = createContext<Workspace | null>(null)

export function WorkspaceProvider({ value, children }: { value: Workspace; children: ReactNode }) {
  return <Context.Provider value={value}>{children}</Context.Provider>
}

export function useWorkspace() {
  const workspace = useContext(Context)
  if (!workspace) throw new Error('Contexte de travail indisponible.')
  return workspace
}
