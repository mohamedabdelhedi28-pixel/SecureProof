export const trustedApiOrigins = ['https://api.secureproof.local', 'https://api.secureproof.me'] as const
const apiOrigins = new Set<string>(trustedApiOrigins)
const loopbackHosts = new Set(['localhost', '127.0.0.1', '[::1]'])

export function resolveApiBase(value: string | undefined, appOrigin: string, development: boolean): string | null {
  const raw = value === undefined ? '/api' : value.trim()
  if (raw !== '/api' && raw !== '/api/' && !/^https?:\/\//i.test(raw)) return null
  if (/[\\\s?#]/.test(raw)) return null

  try {
    const url = new URL(raw, appOrigin)
    if (url.username || url.password || !/^\/api\/?$/.test(url.pathname)) return null
    const loopback = loopbackHosts.has(url.hostname)
    if (url.protocol !== 'https:' && !(url.protocol === 'http:' && loopback)) return null
    if (url.origin !== appOrigin && !apiOrigins.has(url.origin) && !(development && loopback)) return null
    return url.origin + '/api'
  } catch {
    return null
  }
}
