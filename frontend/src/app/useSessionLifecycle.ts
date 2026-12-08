import { useEffect } from 'react'
import { restoreSession } from '../services/authApi'
import { useAuthStore } from '../store/authStore'

export function useSessionLifecycle() {
  const startSession = useAuthStore((state) => state.startSession)

  useEffect(() => {
    const controller = new AbortController()
    restoreSession(controller.signal).then((session) => {
      if (!controller.signal.aborted && session) startSession(session)
    })
    return () => controller.abort()
  }, [])
}
