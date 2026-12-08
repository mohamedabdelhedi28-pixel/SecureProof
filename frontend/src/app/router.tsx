import { CloudOff } from 'lucide-react'
import { lazy, Suspense, type ReactElement } from 'react'
import { matchRoutes, Navigate, Outlet, Route, Routes, useLocation } from 'react-router-dom'
import { NotificationProvider } from '../components/feedback/Notifications'
import { ContentState, LinkButton, Skeleton } from '../components/ui/Primitives'
import { AccountDetailsPage, AccountsPage } from '../features/administration/AccountPages'
import { AuditDetailsPage, AuditPage } from '../features/audit/AuditPages'
import { AccessDeniedPage, AuthPage, NotFoundPage, SessionExpiredPage } from '../features/authentication/AuthPages'
import { CopiesPage, CopyDetailsPage } from '../features/distributions/CopyPages'
import { DistributionDetailsPage, DistributionsPage, NewDistributionPage } from '../features/distributions/DistributionPages'
import { DocumentDetailsPage, DocumentsPage, ImportDocumentPage } from '../features/documents/DocumentPages'
import { InvestigationDetailsPage, InvestigationsPage, NewInvestigationPage } from '../features/investigation/InvestigationPages'
import { ProtectionPage } from '../features/protection/ProtectionPage'
import { VerificationPage } from '../features/verification/VerificationPage'
import { PublicLayout } from './layouts/PublicLayout'
import { WorkspaceLayout } from './layouts/WorkspaceLayout'
import { mayView, startRoute, type Permission } from './policy'
import { useWorkspace } from './workspace'
import type { Role } from '../types/workspace'

const DashboardPage = lazy(() => import('../features/dashboard/DashboardPage'))

const workspaceRoutes: { path: string; permission: Permission; element: ReactElement }[] = [
  { path: '/tableau-de-bord', permission: 'dashboard', element: <DashboardPage /> },
  { path: '/documents', permission: 'documents', element: <DocumentsPage /> },
  { path: '/documents/importer', permission: 'documents', element: <ImportDocumentPage /> },
  { path: '/documents/:id', permission: 'documentDetail', element: <DocumentDetailsPage /> },
  { path: '/documents/:id/protection', permission: 'protection', element: <ProtectionPage /> },
  { path: '/verification', permission: 'verification', element: <VerificationPage /> },
  { path: '/distributions', permission: 'distributions', element: <DistributionsPage /> },
  { path: '/distributions/nouvelle', permission: 'distributions', element: <NewDistributionPage /> },
  { path: '/distributions/:id', permission: 'distributions', element: <DistributionDetailsPage /> },
  { path: '/copies', permission: 'copies', element: <CopiesPage /> },
  { path: '/copies/:id', permission: 'copies', element: <CopyDetailsPage /> },
  { path: '/investigations', permission: 'investigations', element: <InvestigationsPage /> },
  { path: '/investigations/nouvelle', permission: 'newInvestigation', element: <NewInvestigationPage /> },
  { path: '/investigations/:id', permission: 'investigations', element: <InvestigationDetailsPage /> },
  { path: '/investigations/:id/rapport', permission: 'investigations', element: <InvestigationDetailsPage report /> },
  { path: '/administration/utilisateurs', permission: 'accounts', element: <AccountsPage /> },
  { path: '/administration/utilisateurs/nouveau', permission: 'accounts', element: <AccountDetailsPage create /> },
  { path: '/administration/utilisateurs/:id', permission: 'accounts', element: <AccountDetailsPage /> },
  { path: '/administration/audit', permission: 'audit', element: <AuditPage /> },
  { path: '/administration/audit/:id', permission: 'audit', element: <AuditDetailsPage /> },
]

function returnRoute(role: Role, target: unknown) {
  if (typeof target === 'string' && /^\/[A-Za-z0-9_-]+(?:\/[A-Za-z0-9_-]+)*\/?$/.test(target)) {
    const route = matchRoutes(workspaceRoutes, target)?.[0]?.route
    if (route && mayView(route.permission, role, false)) return target
  }
  return startRoute(role)
}

function RequireIdentity() {
  const { identity, preview, sessionEnd } = useWorkspace()
  const { pathname } = useLocation()
  if (identity) return <Outlet />
  const state = sessionEnd === 'logout' || preview ? undefined : { returnPath: pathname }
  return <Navigate to={sessionEnd === 'expired' ? '/session-expiree' : '/connexion'} replace state={state} />
}

function RequirePermission({ permission, children }: { permission: Permission; children: ReactElement }) {
  const { identity, preview } = useWorkspace()
  if (!identity) return <Navigate to="/connexion" replace />
  if (!mayView(permission, identity.role, import.meta.env.DEV && !!preview)) return <Navigate to="/acces-refuse" replace />
  return <Suspense fallback={<Skeleton />}>{children}</Suspense>
}

function Home() {
  const { identity } = useWorkspace()
  return <Navigate replace to={identity ? startRoute(identity.role) : '/connexion'} />
}

function OfflinePage() {
  const { identity } = useWorkspace()
  return <ContentState topLevel icon={CloudOff} title="Hors connexion" action={<LinkButton to={identity ? '/tableau-de-bord' : '/connexion'}>Revenir à l’espace de travail</LinkButton>}>
    Rétablissez votre connexion pour accéder aux services SecureProof.
  </ContentState>
}

export function AppRoutes() {
  return <NotificationProvider>
    <Routes>
      <Route path="/" element={<Home />} />
      <Route element={<PublicLayout />}>
        <Route path="/connexion" element={<AuthPage key="login" returnRoute={returnRoute} />} />
        <Route path="/inscription" element={<AuthPage key="register" register returnRoute={returnRoute} />} />
        <Route path="/session-expiree" element={<SessionExpiredPage />} />
        <Route path="/acces-refuse" element={<AccessDeniedPage />} />
        <Route path="/hors-ligne" element={<OfflinePage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Route>
      <Route element={<RequireIdentity />}>
        <Route element={<WorkspaceLayout />}>
          {workspaceRoutes.map(({ path, permission, element }) => <Route key={path} path={path}
            element={<RequirePermission permission={permission}>{element}</RequirePermission>} />)}
        </Route>
      </Route>
    </Routes>
  </NotificationProvider>
}
