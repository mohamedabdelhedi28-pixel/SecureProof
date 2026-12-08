import { useAuthStore } from '../store/authStore'
import { normalizeApiError } from './apiError'
import { restoreSession } from './authApi'

const channel = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('secureproof-session')
let probe: { controller: AbortController; promise: Promise<void> } | undefined

export function announceSessionChange() {
  channel?.postMessage('changed')
}

export function onSessionChange(listener: () => void) {
  const receive = (event: MessageEvent) => { if (event.data === 'changed') listener() }
  channel?.addEventListener('message', receive)
  return () => channel?.removeEventListener('message', receive)
}

export async function restoreWorkspace(signal: AbortSignal) {
  try {
    const session = await restoreSession(signal)
    if (signal.aborted) return
    if (session) useAuthStore.getState().startSession(session)
    else useAuthStore.getState().finishRestoration()
  } catch (error) {
    if (!signal.aborted) useAuthStore.getState().finishRestoration(normalizeApiError(error))
  }
}

export function confirmExpiredSession(controller: AbortController) {
  if (probe?.controller === controller) return probe.promise
  // Let a concurrent successful response deliver its renewed cookie before checking /me.
  const promise = new Promise<void>((resolve) => window.setTimeout(resolve, 150)).then(async () => {
    const state = useAuthStore.getState()
    if (controller.signal.aborted || !state.session || state.requests !== controller) return
    try {
      const session = await restoreSession(controller.signal)
      if (controller.signal.aborted) return
      if (!session) {
        state.endSession('expired')
      } else if (session.user.id !== state.session.user.id || session.user.role !== state.session.user.role ||
        session.csrfToken !== state.session.csrfToken) {
        state.startSession(session)
      }
    } catch {
      // Keep the server session uncertain when the status itself cannot be confirmed.
    }
  }).finally(() => {
    if (probe?.controller === controller) probe = undefined
  })
  probe = { controller, promise }
  return promise
}
