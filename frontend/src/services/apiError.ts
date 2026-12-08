import axios from 'axios'

type Kind = 'configuration' | 'http' | 'network' | 'timeout' | 'canceled' | 'protocol'

interface ProblemDetails {
  type?: string
  status?: number
}

const kindMessages: Record<Kind, string> = {
  configuration: 'L’adresse de l’API SecureProof est invalide ou non autorisée.',
  http: 'La demande a été refusée par le serveur.',
  network: 'Impossible de joindre le service SecureProof. Vérifiez votre connexion.',
  timeout: 'Le délai de réponse du serveur est dépassé.',
  canceled: 'La demande a été annulée.',
  protocol: 'Le serveur a envoyé une réponse inattendue.',
}

export class ApiError extends Error {
  readonly retryAt?: number

  constructor(
    readonly kind: Kind,
    readonly status?: number,
    readonly problem?: ProblemDetails,
    readonly retryAfterSeconds?: number,
  ) {
    super(kindMessages[kind])
    this.name = 'ApiError'
    if (retryAfterSeconds) this.retryAt = Date.now() + retryAfterSeconds * 1000
  }
}

export function jsonObject(value: unknown): Record<string, unknown> | null {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
    ? value as Record<string, unknown>
    : null
}

export function normalizeApiError(error: unknown): ApiError {
  if (error instanceof ApiError) return error
  if (!axios.isAxiosError(error)) return new ApiError('protocol')
  if (axios.isCancel(error)) return new ApiError('canceled')
  if (error.code === 'ETIMEDOUT' || error.code === 'ECONNABORTED') return new ApiError('timeout')
  if (!error.response) return new ApiError('network')

  const { status, headers, data } = error.response
  const contentType = headers['content-type']
  const body = typeof contentType === 'string' && contentType.toLowerCase().split(';')[0].trim() === 'application/problem+json'
    ? jsonObject(data)
    : null
  // Keep safe classification fields. Problem text and instance URLs can contain private server data.
  const problem = body ? {
    type: typeof body.type === 'string' && body.type.length <= 256 ? body.type : undefined,
    status: Number.isInteger(body.status) && body.status === status ? status : undefined,
  } : undefined
  const retryAfter = headers['retry-after']
  let seconds: number | undefined
  if (typeof retryAfter === 'string' && retryAfter.trim()) {
    const value = /^\d+$/.test(retryAfter) ? Number(retryAfter) : Math.ceil((Date.parse(retryAfter) - Date.now()) / 1000)
    if (Number.isSafeInteger(value) && value >= 0) seconds = value
  }
  return new ApiError('http', status, problem, seconds)
}

export function isReauthentication(error: ApiError) {
  return error.status === 401 && error.problem?.type === 'https://secureproof.me/errors/reauthentication-required'
}

export function apiErrorMessage(error: ApiError, context?: 'login' | 'upload'): string {
  if (error.kind !== 'http') return error.message
  switch (error.status) {
    case 400: return context === 'upload' ? 'Le serveur a refusé le PDF. Vérifiez le fichier et sa taille.' : 'Le serveur a rejeté les données saisies.'
    case 401: return context === 'login' ? 'Adresse e-mail ou mot de passe incorrect.'
      : isReauthentication(error) ? 'Confirmez votre identité pour continuer.' : 'La session n’a pas pu être confirmée.'
    case 403: return 'Vous n’êtes pas autorisé à effectuer cette opération.'
    case 404: return 'La ressource demandée est indisponible.'
    case 409: return 'La demande entre en conflit avec l’état actuel de la ressource.'
    case 410: return 'L’accès à cette copie a été révoqué.'
    case 413: return 'Le fichier dépasse la taille acceptée par le serveur.'
    case 415: return 'Le format envoyé n’est pas accepté par le serveur.'
    case 422: return 'Le moteur a refusé ce PDF. Vérifiez sa structure, son contenu et le nombre de pages.'
    case 429: return error.retryAfterSeconds && error.retryAfterSeconds > 0
      ? 'Trop de demandes. Réessayez dans ' + error.retryAfterSeconds + ' s.'
      : 'Trop de demandes. Réessayez dans quelques instants.'
    case 503: return error.retryAfterSeconds
      ? 'Le moteur est indisponible. Réessayez dans ' + error.retryAfterSeconds + ' s.'
      : 'Le service SecureProof est momentanément indisponible.'
    default: return error.status && error.status >= 500
      ? 'Le service SecureProof est momentanément indisponible.'
      : error.message
  }
}
