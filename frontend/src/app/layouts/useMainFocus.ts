import { useEffect, useRef } from 'react'
import { useLocation } from 'react-router-dom'

export function useMainFocus() {
  const main = useRef<HTMLElement>(null)
  const { pathname } = useLocation()

  useEffect(() => {
    main.current?.focus({ preventScroll: true })
    window.scrollTo(0, 0)
  }, [pathname])

  return main
}
