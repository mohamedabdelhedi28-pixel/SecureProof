import { create } from 'zustand'
import type { BearerSession } from '../types/api'

interface ActiveSession extends BearerSession {
  controller: AbortController
}

interface AuthState {
  session: ActiveSession | null
  sessionEnd: 'expired' | 'logout' | null
  lastActivity: number
  startSession: (session: BearerSession) => void
  endSession: () => void
  expireSession: (id: string) => void
  deadline: () => number
  checkSession: (id: string) => boolean
  recordActivity: (id: string) => void
}

const idleLimit = 15 * 60 * 1000
const absoluteLimit = 8 * 60 * 60 * 1000

export const useAuthStore = create<AuthState>((set, get) => ({
  session: null,
  sessionEnd: null,
  lastActivity: 0,
  startSession: (session) => {
    get().session?.controller.abort()
    set({ session: { ...session, controller: new AbortController() }, sessionEnd: null, lastActivity: Date.now() })
  },
  endSession: () => {
    get().session?.controller.abort()
    set({ session: null, sessionEnd: 'logout', lastActivity: 0 })
  },
  expireSession: (id) => {
    const { session } = get()
    if (session?.id !== id) return
    session.controller.abort()
    set({ session: null, sessionEnd: 'expired', lastActivity: 0 })
  },
  deadline: () => {
    const { session, lastActivity } = get()
    return session ? Math.min(session.expiresAt, session.issuedAt + absoluteLimit, lastActivity + idleLimit) : 0
  },
  checkSession: (id) => {
    const auth = get()
    if (auth.session?.id !== id) return false
    if (Date.now() < auth.deadline()) return true
    auth.expireSession(id)
    return false
  },
  recordActivity: (id) => {
    if (get().checkSession(id)) set({ lastActivity: Date.now() })
  },
}))
