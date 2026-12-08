import { create } from 'zustand'
import type { ApiError } from '../services/apiError'
import type { CookieSession } from '../types/api'

interface AuthState {
  session: CookieSession | null
  sessionEnd: 'expired' | 'logout' | null
  initializing: boolean
  initializationError: ApiError | null
  generation: number
  requests: AbortController
  startSession: (session: CookieSession, renewed?: boolean) => void
  startRestoration: () => void
  finishRestoration: (error?: ApiError) => void
  endSession: (reason: 'expired' | 'logout') => void
}

export const useAuthStore = create<AuthState>((set) => ({
  session: null,
  sessionEnd: null,
  initializing: true,
  initializationError: null,
  generation: 0,
  requests: new AbortController(),
  startSession: (session, renewed = false) => set((state) => {
    state.requests.abort()
    return {
      session, sessionEnd: null, initializing: false, initializationError: null,
      requests: new AbortController(), generation: state.generation + (renewed ? 0 : 1),
    }
  }),
  startRestoration: () => set((state) => {
    state.requests.abort()
    return {
      session: null, sessionEnd: null, initializing: true, initializationError: null,
      requests: new AbortController(), generation: state.generation + 1,
    }
  }),
  finishRestoration: (error) => set({ initializing: false, initializationError: error ?? null }),
  endSession: (reason) => set((state) => {
    state.requests.abort()
    return {
      session: null, sessionEnd: reason, initializing: false, initializationError: null,
      requests: new AbortController(), generation: state.generation + 1,
    }
  }),
}))
