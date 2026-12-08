import { FileCheck2, Fingerprint, ShieldCheck } from 'lucide-react'
import { Link, Outlet } from 'react-router-dom'
import { Brand } from '../../components/ui/Primitives'
import { useMainFocus } from './useMainFocus'

export function PublicLayout() {
  const main = useMainFocus()
  return <div className="auth-shell">
    <a href="#contenu" className="skip-link" onClick={(event) => { event.preventDefault(); main.current?.focus() }}>Aller au contenu</a>
    <section className="auth-main" aria-label="Accès à SecureProof">
      <header><Link to="/" aria-label="SecureProof, accueil"><Brand /></Link></header>
      <main ref={main} id="contenu" className="auth-content" tabIndex={-1}><Outlet /></main>
      <footer>SecureProof · SUP’COM · Sécurité applicative</footer>
    </section>
    <aside className="auth-side" aria-label="Présentation de SecureProof">
      <div className="auth-graphic" aria-hidden="true">
        <div className="auth-graphic-ring auth-ring-outer" />
        <div className="auth-graphic-ring auth-ring-inner" />
        <div className="auth-graphic-mark"><ShieldCheck size={72} strokeWidth={1.25} /></div>
        <div className="auth-graphic-icon auth-graphic-file"><FileCheck2 size={22} strokeWidth={1.7} /></div>
        <div className="auth-graphic-icon auth-graphic-fingerprint"><Fingerprint size={25} strokeWidth={1.7} /></div>
      </div>
      <div className="auth-side-copy"><h2>Protection et traçabilité des PDF</h2>
        <p>Suivez les versions de vos documents, leurs copies distribuées et les résultats d’investigation dans un espace dédié.</p>
      </div>
    </aside>
  </div>
}
