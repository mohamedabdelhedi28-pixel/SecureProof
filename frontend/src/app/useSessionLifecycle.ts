import { useCallback, useEffect, useRef } from 'react'
import { isOnline } from '../pwa/connectivity'
import { confirmExpiredSession, onSessionChange, restoreWorkspace } from '../services/sessionSync'
import { useAuthStore } from '../store/authStore'

const lockAfter = 15 * 60_000

export function useSessionLifecycle() {
  const restoration = useRef<AbortController>()
  const restore = useCallback(() => {
    restoration.current?.abort()
    useAuthStore.getState().startRestoration()
    restoration.current = new AbortController()
    void restoreWorkspace(restoration.current.signal)
  }, [])

  useEffect(() => {
    restore()
    const unsubscribe = onSessionChange(restore)
    return () => { restoration.current?.abort(); unsubscribe() }
  }, [restore])

  useEffect(() => {
    let timer: number | undefined
    let lastActivity = Date.now()
    let lastProbe = Date.now()
    function check() {
      const state = useAuthStore.getState()
      if (!state.session) return
      if (Date.now() - lastActivity >= lockAfter) {
        state.endSession('expired')
      } else if (document.visibilityState === 'visible' && isOnline() && Date.now() - lastProbe >= 60_000) {
        lastProbe = Date.now()
        void confirmExpiredSession(state.requests)
      }
    }
    function record() {
      lastActivity = Date.now()
      window.clearTimeout(timer)
      if (useAuthStore.getState().session) timer = window.setTimeout(check, lockAfter)
    }
    function activity(event: Event) {
      if (event.isTrusted) { check(); record() }
    }
    const events = ['pointerdown', 'keydown', 'touchstart']
    const unsubscribe = useAuthStore.subscribe((next, previous) => {
      if (next.session !== previous.session) record()
    })
    events.forEach((event) => window.addEventListener(event, activity, { passive: true }))
    window.addEventListener('pageshow', check)
    window.addEventListener('online', check)
    document.addEventListener('visibilitychange', check)
    return () => {
      unsubscribe()
      events.forEach((event) => window.removeEventListener(event, activity))
      window.removeEventListener('pageshow', check)
      window.removeEventListener('online', check)
      document.removeEventListener('visibilitychange', check)
      window.clearTimeout(timer)
    }
  }, [])

  return restore
}
