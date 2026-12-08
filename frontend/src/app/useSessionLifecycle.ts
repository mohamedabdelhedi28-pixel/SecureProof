import { useEffect } from 'react'
import { restoreSession } from '../services/authApi'
import { useAuthStore } from '../store/authStore'

export function useSessionLifecycle() {
  const { startSession, expireSession } = useAuthStore()

  useEffect(() => {
    const controller = new AbortController()
    restoreSession(controller.signal).then((session) => {
      if (controller.signal.aborted) return
      if (session) startSession(session)
      else expireSession()
    })
    return () => controller.abort()
  }, [])
}
