import { ClipboardList, FileCheck2, Files, FileSearch, FolderDown, LayoutDashboard, Send, Users, type LucideIcon } from 'lucide-react'
import type { Role } from '../types/workspace'

type Policy = {
  roles: readonly Role[]
  currentRoles?: readonly Role[]
  nav?: { label: string; to: string; icon: LucideIcon }
}

export const policy = {
  dashboard: {
    roles: ['EMETTEUR', 'DESTINATAIRE', 'ANALYSTE', 'ADMIN', 'SUBMITTER', 'VERIFIER'],
    nav: { label: 'Tableau de bord', to: '/tableau-de-bord', icon: LayoutDashboard },
  },
  documents: {
    roles: ['EMETTEUR'],
    currentRoles: ['ADMIN', 'SUBMITTER'],
    nav: { label: 'Mes documents', to: '/documents', icon: Files },
  },
  documentDetail: { roles: ['EMETTEUR'], currentRoles: ['ADMIN', 'SUBMITTER', 'VERIFIER'] },
  protection: { roles: ['EMETTEUR'] },
  verification: {
    roles: ['EMETTEUR'],
    currentRoles: ['SUBMITTER'],
    nav: { label: 'Vérification d’intégrité', to: '/verification', icon: FileCheck2 },
  },
  distributions: {
    roles: ['EMETTEUR'],
    nav: { label: 'Distributions', to: '/distributions', icon: Send },
  },
  copies: {
    roles: ['DESTINATAIRE'],
    nav: { label: 'Mes copies', to: '/copies', icon: FolderDown },
  },
  investigations: {
    roles: ['ANALYSTE', 'ADMIN'],
    nav: { label: 'Investigations', to: '/investigations', icon: FileSearch },
  },
  newInvestigation: { roles: ['ANALYSTE'] },
  accounts: {
    roles: ['ADMIN'],
    nav: { label: 'Utilisateurs', to: '/administration/utilisateurs', icon: Users },
  },
  audit: {
    roles: ['ADMIN'],
    nav: { label: 'Journal d’audit', to: '/administration/audit', icon: ClipboardList },
  },
} satisfies Record<string, Policy>

export type Permission = keyof typeof policy

export function mayView(permission: Permission, role: Role, preview: boolean) {
  const rule: Policy = policy[permission]
  return rule.roles.includes(role) || (!preview && !!rule.currentRoles?.includes(role))
}

export function navigationFor(role: Role, preview: boolean) {
  return (Object.keys(policy) as Permission[]).flatMap((permission) => {
    const { nav }: Policy = policy[permission]
    return nav && mayView(permission, role, preview) ? [nav] : []
  })
}

export function startRoute(role: Role) {
  return role === 'EMETTEUR' || role === 'SUBMITTER' ? '/documents' : '/tableau-de-bord'
}
