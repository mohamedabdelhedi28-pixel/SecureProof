import { createContext, useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import { CheckCircle2, Info, X } from 'lucide-react'
import { useLocation } from 'react-router-dom'
import { Button } from '../ui/Primitives'

type Notify = (message: string, tone?: 'success' | 'info') => void
const Context = createContext<Notify>(() => {})

export function NotificationProvider({ children }: { children: ReactNode }) {
  const [message, setMessage] = useState<{ text: string; tone: 'success' | 'info' } | null>(null)
  const timer = useRef<number | undefined>(undefined)
  const { pathname } = useLocation()
  useEffect(() => {
    setMessage(null)
    return () => window.clearTimeout(timer.current)
  }, [pathname])
  const notify: Notify = (text, tone = 'info') => {
    window.clearTimeout(timer.current)
    setMessage({ text, tone })
    timer.current = window.setTimeout(() => setMessage(null), 5500)
  }
  const Icon = message?.tone === 'success' ? CheckCircle2 : Info
  return <Context.Provider value={notify}>
    {children}
    <div className="toast-region" role="status" aria-live="polite">
      {message && <div className="toast">
        <Icon size={19} aria-hidden="true" />
        <span>{message.text}</span>
        <Button variant="ghost" className="icon-button" onClick={() => setMessage(null)} aria-label="Fermer la notification"><X size={17} aria-hidden="true" /></Button>
      </div>}
    </div>
  </Context.Provider>
}

export function useNotify() {
  return useContext(Context)
}
