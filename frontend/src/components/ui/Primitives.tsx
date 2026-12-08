import { forwardRef, useEffect, useId, useRef, type ButtonHTMLAttributes, type ReactNode } from 'react'
import { AlertCircle, Check, ChevronRight, CloudOff, Info, LoaderCircle, X, type LucideIcon } from 'lucide-react'
import { Link } from 'react-router-dom'

type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger'

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant
  icon?: ReactNode
}

export const Button = forwardRef<HTMLButtonElement, ButtonProps>(function Button(
  { variant = 'primary', type = 'button', icon, children, className = '', ...props }, ref,
) {
  return <button ref={ref} type={type} className={'button button-' + variant + ' ' + className} {...props}>{icon}{children}</button>
})

export function LinkButton({ to, children, icon, variant = 'secondary' }: {
  to: string; children: ReactNode; icon?: ReactNode; variant?: ButtonVariant
}) {
  return <Link className={'button button-' + variant} to={to}>{icon}{children}</Link>
}

export function Brand() {
  return (
    <span className="brand">
      <img src="/secureproof.svg" width={36} height={36} alt="" />
      <span>Secure<span className="brand-accent">Proof</span></span>
    </span>
  )
}

export function PageHeading({ title, description, actions, parents = [] }: {
  title: string; description?: string; actions?: ReactNode; parents?: { to: string; label: string }[]
}) {
  return (
    <div className="page-heading">
      {parents.length > 0 && <nav aria-label="Fil d’Ariane" className="crumbs">
        {parents.map((parent) => <span key={parent.to}><Link to={parent.to}>{parent.label}</Link><ChevronRight size={13} aria-hidden="true" /></span>)}
        <span aria-current="page">{title}</span>
      </nav>}
      <div className="heading-row">
        <div><h1>{title}</h1>{description && <p>{description}</p>}</div>
        {actions && <div className="heading-actions">{actions}</div>}
      </div>
    </div>
  )
}

export function Card({ title, description, children, actions, className = '' }: {
  title?: string; description?: string; children: ReactNode; actions?: ReactNode; className?: string
}) {
  return <section className={'card ' + className}>
    {(title || actions) && <div className="card-heading">
      <div>{title && <h2>{title}</h2>}{description && <p>{description}</p>}</div>
      {actions}
    </div>}
    {children}
  </section>
}

export type Tone = 'neutral' | 'teal' | 'success' | 'warning' | 'danger'

export function Badge({ tone = 'neutral', children, dot = true }: { tone?: Tone; children: ReactNode; dot?: boolean }) {
  return <span className={'badge badge-' + tone}>{dot && <span className="badge-dot" aria-hidden="true"/>}{children}</span>
}

export function Field({ label, id, hint, error, children }: {
  label: string; id: string; hint?: string; error?: string; children: ReactNode
}) {
  return <div className="field">
    <label htmlFor={id}>{label}</label>
    {children}
    {error ? <p id={id + '-error'} className="field-error" role="alert">{error}</p>
      : hint && <p id={id + '-hint'} className="field-hint">{hint}</p>}
  </div>
}

export function Notice({ tone = 'info', title, children }: {
  tone?: 'info' | 'warning' | 'success' | 'error'; title?: string; children?: ReactNode
}) {
  const Icon = tone === 'success' ? Check : tone === 'warning' || tone === 'error' ? AlertCircle : Info
  return <div className={'notice notice-' + tone} role={tone === 'error' ? 'alert' : undefined}>
    <Icon size={18} aria-hidden="true" />
    <div>{title && <strong>{title}</strong>}{children && <div>{children}</div>}</div>
  </div>
}

export function ContentState({ icon: Icon = CloudOff, title, children, action, topLevel = false }: {
  icon?: LucideIcon; title: string; children?: ReactNode; action?: ReactNode; topLevel?: boolean
}) {
  const Heading = topLevel ? 'h1' : 'h2'
  return <div className="content-state">
    <span className="state-icon"><Icon size={22} aria-hidden="true" /></span>
    <Heading>{title}</Heading>
    {children && <p>{children}</p>}
    {action}
  </div>
}

export function Unavailable({ children }: { children: ReactNode }) {
  return <Notice title="Service indisponible">{children}</Notice>
}

export function Loading({ text = 'Chargement…' }: { text?: string }) {
  return <span className="loading" role="status"><LoaderCircle size={17} aria-hidden="true" />{text}</span>
}

export function Skeleton() {
  return <div className="card skeleton-card" role="status" aria-label="Chargement de la page">
    <div className="skeleton skeleton-title" />
    <div className="skeleton" />
    <div className="skeleton" />
  </div>
}

export function Dialog({ title, children, footer, onClose, className = '' }: {
  title: string; children: ReactNode; footer?: ReactNode; onClose: () => void; className?: string
}) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()

  useEffect(() => {
    const dialog = ref.current
    const previous = document.activeElement
    dialog?.showModal()
    return () => {
      dialog?.close()
      if (previous instanceof HTMLElement && previous.isConnected) previous.focus({ preventScroll: true })
    }
  }, [])

  return <dialog ref={ref} className={'modal ' + className} aria-labelledby={titleId}
    onCancel={(event) => { event.preventDefault(); onClose() }}>
    <div className="modal-heading">
      <h2 id={titleId}>{title}</h2>
      <Button variant="ghost" className="icon-button" aria-label="Fermer" onClick={onClose}><X size={19} aria-hidden="true" /></Button>
    </div>
    <div className="modal-body">{children}</div>
    {footer && <div className="modal-footer">{footer}</div>}
  </dialog>
}
