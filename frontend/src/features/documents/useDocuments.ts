import { useEffect, useState } from 'react'
import { useOnline } from '../../pwa/connectivity'
import { normalizeApiError, type ApiError } from '../../services/apiError'
import { getDocument, listDocuments } from '../../services/documentsApi'

type Result<T> = { status: 'idle' | 'loading' } | { status: 'error'; error: ApiError } | { status: 'ready'; data: T }

function useDocumentQuery<T>(key: string | null, load: (key: string, signal: AbortSignal) => Promise<T>) {
  const online = useOnline()
  const [attempt, setAttempt] = useState(0)
  const [snapshot, setSnapshot] = useState<{ key: string; attempt: number; result: Result<T> } | null>(null)

  useEffect(() => {
    if (key === null) return
    if (!online) {
      setSnapshot(null)
      return
    }
    const controller = new AbortController()
    void load(key, controller.signal).then((data) => {
      if (!controller.signal.aborted) setSnapshot({ key, attempt, result: { status: 'ready', data } })
    }).catch((cause: unknown) => {
      if (!controller.signal.aborted) setSnapshot({ key, attempt, result: { status: 'error', error: normalizeApiError(cause) } })
    })
    return () => controller.abort()
  }, [key, attempt, load, online])

  const result: Result<T> = key === null || !online ? { status: 'idle' }
    : snapshot?.key === key && snapshot.attempt === attempt ? snapshot.result
    : { status: 'loading' }
  return { result, retry: () => setAttempt((current) => current + 1) }
}

function loadList(_key: string, signal: AbortSignal) {
  return listDocuments(signal)
}

export function useDocuments(enabled: boolean) {
  return useDocumentQuery(enabled ? 'documents' : null, loadList)
}

export function useDocument(id: string | undefined) {
  return useDocumentQuery(id ?? null, getDocument)
}
