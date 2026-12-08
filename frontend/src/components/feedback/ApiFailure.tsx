import { apiErrorMessage, type ApiError } from '../../services/apiError'
import { Button, Notice } from '../ui/Primitives'

export function ApiFailure({ error, retry }: { error: ApiError; retry: () => void }) {
  return <div className="form-stack">
    <Notice tone="error">{apiErrorMessage(error)}</Notice>
    <div><Button variant="secondary" onClick={retry}>Réessayer</Button></div>
  </div>
}
