import { create } from 'zustand'
import type { CookieSession } from '../types/api'

interface AuthState {
  session: CookieSession | null
  sessionEnd: 'expired' | 'logout' | null
  startSession: (session: CookieSession) => void
  endSession: () => void
  expireSession: () => void
}

export const useAuthStore = create<AuthState>((set) => ({
  session: null,
  sessionEnd: null,
  startSession: (session) => set({ session, sessionEnd: null }),
  endSession: () => set({ session: null, sessionEnd: 'logout' }),
  // A 401 without an open session (visitor, wrong password) is not an expiry.
  expireSession: () => set((state) => (state.session ? { session: null, sessionEnd: 'expired' } : state)),
}))
