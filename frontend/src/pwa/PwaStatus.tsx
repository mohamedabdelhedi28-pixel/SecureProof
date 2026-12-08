import { Download, RefreshCw, WifiOff } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Button } from '../components/ui/Primitives'
import { lockForUpdate, useUpdateActivity } from './activity'
import { useOnline } from './connectivity'

interface InstallPrompt extends Event {
  prompt(): Promise<unknown>
}

type Update = 'none' | 'waiting' | 'reload'

export function PwaStatus() {
  const online = useOnline()
  const { operations, applying } = useUpdateActivity()
  const [update, setUpdate] = useState<Update>('none')
  const [updateFailed, setUpdateFailed] = useState(false)
  const [installPrompt, setInstallPrompt] = useState<InstallPrompt | null>(null)
  const registration = useRef<ServiceWorkerRegistration | null>(null)
  const timer = useRef<number | undefined>(undefined)
  const requestedActivation = useRef(false)

  useEffect(() => {
    if (!import.meta.env.PROD || !window.isSecureContext || !('serviceWorker' in navigator)) return
    const workers = navigator.serviceWorker
    let current = workers.controller
    let disposed = false
    let observed: ServiceWorker | null = null

    function showWaiting() {
      if (registration.current?.waiting && workers.controller) {
        setUpdate((previous) => previous === 'reload' ? previous : 'waiting')
      }
    }

    function watchInstalling() {
      observed?.removeEventListener('statechange', showWaiting)
      observed = registration.current?.installing ?? null
      observed?.addEventListener('statechange', showWaiting)
      showWaiting()
    }

    function onControllerChange() {
      const next = workers.controller
      if (!next || next === current) return
      const firstActivation = !current
      current = next
      if (requestedActivation.current) {
        requestedActivation.current = false
        window.clearTimeout(timer.current)
        window.location.reload()
      } else if (!firstActivation) {
        setUpdate('reload')
        setUpdateFailed(false)
      }
    }

    function onInstallPrompt(event: Event) {
      event.preventDefault()
      setInstallPrompt(event as InstallPrompt)
    }

    function checkForUpdate() {
      if (navigator.onLine) void registration.current?.update().catch(() => {})
    }

    const onInstalled = () => setInstallPrompt(null)
    workers.addEventListener('controllerchange', onControllerChange)
    window.addEventListener('beforeinstallprompt', onInstallPrompt)
    window.addEventListener('appinstalled', onInstalled)
    window.addEventListener('online', checkForUpdate)
    window.addEventListener('focus', checkForUpdate)

    void workers.register('/sw.js', { scope: '/', updateViaCache: 'none' }).then((result) => {
      if (disposed) return
      registration.current = result
      result.addEventListener('updatefound', watchInstalling)
      watchInstalling()
    }).catch(() => {})

    return () => {
      disposed = true
      window.clearTimeout(timer.current)
      workers.removeEventListener('controllerchange', onControllerChange)
      window.removeEventListener('beforeinstallprompt', onInstallPrompt)
      window.removeEventListener('appinstalled', onInstalled)
      window.removeEventListener('online', checkForUpdate)
      window.removeEventListener('focus', checkForUpdate)
      registration.current?.removeEventListener('updatefound', watchInstalling)
      observed?.removeEventListener('statechange', showWaiting)
    }
  }, [])

  function applyUpdate() {
    if (!navigator.onLine || !lockForUpdate()) return
    setUpdateFailed(false)

    const waiting = registration.current?.waiting
    if (update === 'reload' || !waiting) {
      window.location.reload()
      return
    }

    function failure() {
      requestedActivation.current = false
      useUpdateActivity.setState({ applying: false })
      setUpdateFailed(true)
    }

    requestedActivation.current = true
    try {
      waiting.postMessage({ type: 'ACTIVATE_UPDATE' })
      timer.current = window.setTimeout(failure, 15_000)
    } catch {
      failure()
    }
  }

  async function install() {
    const prompt = installPrompt
    setInstallPrompt(null)
    try {
      await prompt?.prompt()
    } catch {
      // The browser can withdraw its installation prompt before the user opens it.
    }
  }

  if (!online) return <div className="pwa-bar" role="status">
    <WifiOff size={17} aria-hidden="true" /><span><strong>Hors connexion.</strong> Reconnectez-vous pour accéder aux services SecureProof.</span>
  </div>

  if (update !== 'none') return <div className="pwa-bar">
    <RefreshCw size={17} aria-hidden="true" />
    <span role="status">{updateFailed ? 'La mise à jour a échoué. Réessayez.'
      : applying ? 'Mise à jour en cours…'
      : operations ? 'Une mise à jour est prête. Attendez la fin de l’opération en cours.'
      : 'Une nouvelle version est prête. Le rechargement ferme la session en cours.'}</span>
    <Button variant="secondary" onClick={applyUpdate} disabled={!!operations || applying}>Recharger pour mettre à jour</Button>
  </div>

  if (installPrompt) return <div className="pwa-bar pwa-install">
    <Button variant="ghost" icon={<Download size={16} aria-hidden="true" />} onClick={() => void install()}>Installer SecureProof</Button>
  </div>

  return null
}
