import { useEffect, useState } from 'react'
import type { ApiError } from './apiError'

export function retryDelayed(error: ApiError | null | undefined) {
  return (error?.retryAt ?? 0) > Date.now()
}

export function useRetryDelay(error: ApiError | null | undefined) {
  const [, redraw] = useState(0)
  const remaining = (error?.retryAt ?? 0) - Date.now()
  useEffect(() => {
    if (remaining <= 0) return
    const timeout = window.setTimeout(() => redraw((value) => value + 1), Math.min(remaining, 2_147_483_647))
    return () => window.clearTimeout(timeout)
  }, [remaining])
  return remaining > 0
}
