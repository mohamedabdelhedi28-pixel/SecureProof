import { ClipboardList, FileCheck2, Files, FileSearch, FolderDown, LayoutDashboard, Send, Users, type LucideIcon } from 'lucide-react'
import type { Role } from '../types/workspace'

type Policy = {
  roles: readonly Role[]
  previewRoles?: readonly Role[]
  nav?: { label: string; to: string; icon: LucideIcon }
}

export const policy = {
  dashboard: {
    roles: ['EMETTEUR', 'DESTINATAIRE', 'ANALYSTE', 'ADMIN'],
    nav: { label: 'Tableau de bord', to: '/tableau-de-bord', icon: LayoutDashboard },
  },
  documents: {
    roles: ['EMETTEUR', 'ADMIN'],
    previewRoles: ['EMETTEUR'],
    nav: { label: 'Mes documents', to: '/documents', icon: Files },
  },
  documentDetail: { roles: ['EMETTEUR', 'ADMIN'], previewRoles: ['EMETTEUR'] },
  protection: { roles: ['EMETTEUR', 'ADMIN'], previewRoles: ['EMETTEUR'] },
  verification: {
    roles: ['EMETTEUR', 'ADMIN', 'ANALYSTE'],
    previewRoles: ['EMETTEUR'],
    nav: { label: 'Vérification d’intégrité', to: '/verification', icon: FileCheck2 },
  },
  distributions: {
    roles: ['EMETTEUR', 'ADMIN', 'ANALYSTE'],
    previewRoles: ['EMETTEUR'],
    nav: { label: 'Distributions', to: '/distributions', icon: Send },
  },
  newDistribution: { roles: ['EMETTEUR', 'ADMIN'], previewRoles: ['EMETTEUR'] },
  copies: {
    roles: ['DESTINATAIRE'],
    nav: { label: 'Mes copies', to: '/copies', icon: FolderDown },
  },
  investigations: {
    roles: ['ANALYSTE', 'ADMIN'],
    nav: { label: 'Investigations', to: '/investigations', icon: FileSearch },
  },
  newInvestigation: { roles: ['ANALYSTE', 'ADMIN'], previewRoles: ['ANALYSTE'] },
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
  return (preview ? rule.previewRoles ?? rule.roles : rule.roles).includes(role)
}

export function navigationFor(role: Role, preview: boolean) {
  return (Object.keys(policy) as Permission[]).flatMap((permission) => {
    const { nav }: Policy = policy[permission]
    return nav && mayView(permission, role, preview) ? [nav] : []
  })
}

export function startRoute(role: Role) {
  return role === 'EMETTEUR' ? '/documents' : '/tableau-de-bord'
}
