import { ChevronDown, ChevronRight, FlaskConical, LogOut, Menu, ShieldCheck } from 'lucide-react'
import { startTransition, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { Brand, Button, Dialog } from '../../components/ui/Primitives'
import { roleLabels, targetRoles, type Identity, type TargetRole } from '../../types/workspace'
import { initials } from '../../utils/format'
import { navigationFor, startRoute } from '../policy'
import { useWorkspace } from '../workspace'
import { useMainFocus } from './useMainFocus'

function Sidebar({ identity, preview, onNavigate }: {
  identity: Identity; preview: boolean; onNavigate?: () => void
}) {
  return <>
    <Link to={startRoute(identity.role)} className="sidebar-brand" onClick={onNavigate} aria-label="SecureProof, accueil"><Brand /></Link>
    <nav className="sidebar-nav" aria-label="Navigation principale">
      <p className="nav-caption">Espace de travail</p>
      {navigationFor(identity.role, preview).map(({ label, to, icon: Icon }) =>
        <NavLink key={to} to={to} className={({ isActive }) => 'sidebar-link' + (isActive ? ' is-active' : '')} onClick={onNavigate}>
          <Icon size={19} strokeWidth={1.8} aria-hidden="true" /><span>{label}</span>
        </NavLink>)}
    </nav>
    <div className="sidebar-footer">
      <div className="sidebar-signature"><ShieldCheck size={14} aria-hidden="true" /> SecureProof · SUP’COM</div>
    </div>
  </>
}

export function WorkspaceLayout() {
  const { identity, preview, signOut } = useWorkspace()
  const [drawer, setDrawer] = useState(false)
  const [account, setAccount] = useState(false)
  const main = useMainFocus()
  const location = useLocation()
  const navigate = useNavigate()

  if (!identity) return null
  const links = navigationFor(identity.role, !!preview)
  const section = links.find(({ to }) => location.pathname === to || location.pathname.startsWith(to + '/'))

  return <div className="app-shell">
    <a href="#contenu" className="skip-link" onClick={(event) => { event.preventDefault(); main.current?.focus() }}>Aller au contenu</a>
    <aside className="sidebar"><Sidebar identity={identity} preview={!!preview} /></aside>
    <div className="app-main">
      <header className="topbar">
        <div className="topbar-location">
          <Button variant="ghost" className="mobile-menu icon-button" aria-label="Ouvrir la navigation" aria-haspopup="dialog"
            onClick={() => setDrawer(true)}><Menu size={22} aria-hidden="true" /></Button>
          <span className="topbar-area">Espace de travail</span>
          {section && <><ChevronRight size={14} aria-hidden="true" /><span className="topbar-section">{section.label}</span></>}
        </div>
        <div className="topbar-actions">
          {import.meta.env.DEV && preview && <label className="preview-control">
            <FlaskConical size={16} aria-hidden="true" />
            <select aria-label="Rôle de l’aperçu" value={identity.role} onChange={(event) => {
              const role = event.target.value as TargetRole
              startTransition(() => {
                preview.changeRole(role)
                navigate(startRoute(role))
              })
            }}>
              {targetRoles.map((role) => <option key={role} value={role}>{roleLabels[role]}</option>)}
            </select>
            <ChevronDown size={14} className="select-chevron" aria-hidden="true" />
          </label>}
          <span className="topbar-divider" aria-hidden="true" />
          <button type="button" className="account-button" aria-label="Ouvrir mon compte" aria-haspopup="dialog" onClick={() => setAccount(true)}>
            <span className="avatar" aria-hidden="true">{initials(identity.name)}</span>
            <span className="account-name"><strong>{identity.name}</strong><small>{roleLabels[identity.role]}</small></span>
            <ChevronDown size={15} className="account-chevron" aria-hidden="true" />
          </button>
        </div>
      </header>
      <main ref={main} id="contenu" className="page-content" tabIndex={-1}>
        {import.meta.env.DEV && preview && <div className="preview-strip"><FlaskConical size={15} aria-hidden="true" /><span>Aperçu de développement · Données synthétiques, aucune opération serveur</span></div>}
        <Outlet />
      </main>
    </div>
    {drawer && <Dialog title="Navigation" className="navigation-modal" onClose={() => setDrawer(false)}>
      <Sidebar identity={identity} preview={!!preview} onNavigate={() => setDrawer(false)} />
    </Dialog>}
    {account && <Dialog title="Mon compte" onClose={() => setAccount(false)} footer={
      <Button variant="secondary" icon={<LogOut size={16} aria-hidden="true" />} onClick={() => {
        setAccount(false)
        signOut()
      }}>Se déconnecter</Button>
    }>
      <div className="account-profile">
        <span className="avatar" aria-hidden="true">{initials(identity.name)}</span>
        <div><strong>{identity.name}</strong>{identity.email !== identity.name && <p>{identity.email}</p>}<small>{roleLabels[identity.role]}</small></div>
      </div>
    </Dialog>}
  </div>
}
