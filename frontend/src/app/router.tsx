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
import { LiveProtectionPage, LiveVerificationPage } from '../features/live/DocumentSecurity'
import { LiveCopies, LiveCopyDetails, LiveDistributionDetails, LiveDistributions, LiveNewDistribution } from '../features/live/Distribution'
import { LiveInvestigationDetails, LiveInvestigations, LiveNewInvestigation } from '../features/live/Investigation'
import { LiveAccountDetails, LiveAccounts, LiveNewAccount } from '../features/live/Administration'
import { LiveAudit } from '../features/live/Audit'
import { useOnline } from '../pwa/connectivity'
import { PublicLayout } from './layouts/PublicLayout'
import { WorkspaceLayout } from './layouts/WorkspaceLayout'
import { mayView, startRoute, type Permission } from './policy'
import { useWorkspace } from './workspace'
import type { Role } from '../types/workspace'

const DashboardPage = lazy(() => import('../features/dashboard/DashboardPage'))

const workspaceRoutes: { path: string; permission: Permission; element: ReactElement; previewElement?: ReactElement }[] = [
  { path: '/tableau-de-bord', permission: 'dashboard', element: <DashboardPage /> },
  { path: '/documents', permission: 'documents', element: <DocumentsPage /> },
  { path: '/documents/importer', permission: 'documents', element: <ImportDocumentPage /> },
  { path: '/documents/:id', permission: 'documentDetail', element: <DocumentDetailsPage /> },
  { path: '/documents/:id/protection', permission: 'protection', element: <LiveProtectionPage />, previewElement: import.meta.env.DEV ? <ProtectionPage /> : undefined },
  { path: '/verification', permission: 'verification', element: <LiveVerificationPage />, previewElement: import.meta.env.DEV ? <VerificationPage /> : undefined },
  { path: '/distributions', permission: 'distributions', element: <LiveDistributions />, previewElement: import.meta.env.DEV ? <DistributionsPage /> : undefined },
  { path: '/distributions/nouvelle', permission: 'newDistribution', element: <LiveNewDistribution />, previewElement: import.meta.env.DEV ? <NewDistributionPage /> : undefined },
  { path: '/distributions/:id', permission: 'distributions', element: <LiveDistributionDetails />, previewElement: import.meta.env.DEV ? <DistributionDetailsPage /> : undefined },
  { path: '/copies', permission: 'copies', element: <LiveCopies />, previewElement: import.meta.env.DEV ? <CopiesPage /> : undefined },
  { path: '/copies/:id', permission: 'copies', element: <LiveCopyDetails />, previewElement: import.meta.env.DEV ? <CopyDetailsPage /> : undefined },
  { path: '/investigations', permission: 'investigations', element: <LiveInvestigations />, previewElement: import.meta.env.DEV ? <InvestigationsPage /> : undefined },
  { path: '/investigations/nouvelle', permission: 'newInvestigation', element: <LiveNewInvestigation />, previewElement: import.meta.env.DEV ? <NewInvestigationPage /> : undefined },
  { path: '/investigations/:id', permission: 'investigations', element: <LiveInvestigationDetails />, previewElement: import.meta.env.DEV ? <InvestigationDetailsPage /> : undefined },
  { path: '/investigations/:id/rapport', permission: 'investigations', element: <LiveInvestigationDetails report />, previewElement: import.meta.env.DEV ? <InvestigationDetailsPage report /> : undefined },
  { path: '/administration/utilisateurs', permission: 'accounts', element: <LiveAccounts />, previewElement: import.meta.env.DEV ? <AccountsPage /> : undefined },
  { path: '/administration/utilisateurs/nouveau', permission: 'accounts', element: <LiveNewAccount />, previewElement: import.meta.env.DEV ? <AccountDetailsPage create /> : undefined },
  { path: '/administration/utilisateurs/:id', permission: 'accounts', element: <LiveAccountDetails />, previewElement: import.meta.env.DEV ? <AccountDetailsPage /> : undefined },
  { path: '/administration/audit', permission: 'audit', element: <LiveAudit />, previewElement: import.meta.env.DEV ? <AuditPage /> : undefined },
  { path: '/administration/audit/:id', permission: 'audit', element: <LiveAudit />, previewElement: import.meta.env.DEV ? <AuditDetailsPage /> : undefined },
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
  const online = useOnline()
  if (identity && !preview && !online) return <main><ContentState icon={CloudOff} topLevel title="Hors connexion">
    Rétablissez la connexion pour accéder aux données de votre espace.
  </ContentState></main>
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
  const { preview } = useWorkspace()
  return <NotificationProvider>
    <Routes>
      <Route path="/" element={<Home />} />
      <Route element={<PublicLayout />}>
        <Route path="/connexion" element={<AuthPage returnRoute={returnRoute} />} />
        <Route path="/inscription" element={<Navigate to="/connexion" replace />} />
        <Route path="/session-expiree" element={<SessionExpiredPage />} />
        <Route path="/acces-refuse" element={<AccessDeniedPage />} />
        <Route path="/hors-ligne" element={<OfflinePage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Route>
      <Route element={<RequireIdentity />}>
        <Route element={<WorkspaceLayout />}>
          {workspaceRoutes.map(({ path, permission, element, previewElement }) => <Route key={path} path={path}
            element={<RequirePermission permission={permission}>{preview ? previewElement ?? element : element}</RequirePermission>} />)}
        </Route>
      </Route>
    </Routes>
  </NotificationProvider>
}
