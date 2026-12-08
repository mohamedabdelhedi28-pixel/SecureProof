import { apiErrorMessage, type ApiError } from '../../services/apiError'
import { useRetryDelay } from '../../services/useRetryDelay'
import { Button, Notice } from '../ui/Primitives'

export function ApiFailure({ error, retry }: { error: ApiError; retry: () => void }) {
  const delayed = useRetryDelay(error)
  return <div className="form-stack">
    <Notice tone="error">{apiErrorMessage(error)}</Notice>
    <div><Button variant="secondary" disabled={delayed} onClick={retry}>Réessayer</Button></div>
  </div>
}
