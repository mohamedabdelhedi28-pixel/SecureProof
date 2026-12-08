import { useEffect } from 'react'
import { useAuthStore } from '../store/authStore'

export function useSessionLifecycle(sessionId: string | undefined) {
  useEffect(() => {
    if (!sessionId) return
    const id = sessionId
    let timer: number | undefined

    function schedule() {
      window.clearTimeout(timer)
      const auth = useAuthStore.getState()
      if (!auth.checkSession(id)) return
      timer = window.setTimeout(schedule, Math.max(0, auth.deadline() - Date.now()))
    }

    function activity(event: Event) {
      if (!event.isTrusted || document.visibilityState !== 'visible') return
      useAuthStore.getState().recordActivity(id)
      schedule()
    }

    function forgetSuspendedSession() {
      const auth = useAuthStore.getState()
      if (auth.session?.id === id) auth.endSession()
    }

    const events = ['pointerdown', 'keydown', 'wheel'] as const
    for (const event of events) window.addEventListener(event, activity, { capture: true, passive: true })
    document.addEventListener('visibilitychange', schedule)
    window.addEventListener('focus', schedule)
    window.addEventListener('pageshow', schedule)
    window.addEventListener('pagehide', forgetSuspendedSession)
    schedule()

    return () => {
      window.clearTimeout(timer)
      for (const event of events) window.removeEventListener(event, activity, true)
      document.removeEventListener('visibilitychange', schedule)
      window.removeEventListener('focus', schedule)
      window.removeEventListener('pageshow', schedule)
      window.removeEventListener('pagehide', forgetSuspendedSession)
    }
  }, [sessionId])
}
