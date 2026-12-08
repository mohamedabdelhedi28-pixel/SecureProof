import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import '../styles/globals.css'

if (import.meta.env.DEV) {
  void import('./PreviewApp').then(({ PreviewApp }) => {
    createRoot(document.getElementById('root')!).render(<StrictMode><PreviewApp /></StrictMode>)
  })
}
