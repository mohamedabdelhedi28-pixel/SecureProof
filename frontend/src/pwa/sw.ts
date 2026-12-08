/// <reference lib="webworker" />

interface PrecacheEntry {
  url: string
  integrity?: string
}

declare const self: ServiceWorkerGlobalScope & { __WB_MANIFEST: PrecacheEntry[] }

const entries = self.__WB_MANIFEST
const origin = self.location.origin
const shell = origin + '/index.html'
const prefix = 'secureproof-shell-'
const legacyCache = 'workbox-precache-v2-' + self.registration.scope
const publicPath = /^\/(?:index\.html|manifest\.webmanifest|secureproof\.svg|icons\/icon-(?:192|512|maskable-512)\.png|assets\/[\w-]+\.(?:js|css))$/
const spaPath = /^\/(?:|index\.html|connexion|inscription|session-expiree|acces-refuse|hors-ligne|tableau-de-bord|verification|documents(?:\/[\w-]+(?:\/protection)?)?|distributions(?:\/[\w-]+)?|copies(?:\/[\w-]+)?|investigations(?:\/[\w-]+(?:\/rapport)?)?|administration\/(?:utilisateurs|audit)(?:\/[\w-]+)?)\/?$/
// The plugin also appends an unsigned entry for the manifest. Use only build-checked entries.
const assets = new Map(entries.flatMap(({ url, integrity }) => integrity ? [[new URL(url, origin).href, integrity] as const] : []))

const cacheName = (async () => {
  const bytes = new TextEncoder().encode(JSON.stringify([...assets].sort()))
  const digest = await crypto.subtle.digest('SHA-256', bytes)
  return prefix + Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, '0')).join('')
})()

async function installShell() {
  if (!assets.has(shell)) throw new Error('Interface hors ligne introuvable')
  const downloads = await Promise.all([...assets].map(async ([href, integrity]) => {
    const url = new URL(href)
    if (url.origin !== origin || url.search || url.hash || !publicPath.test(url.pathname) || !integrity) {
      throw new Error('Ressource interdite dans le précache')
    }
    const response = await fetch(url, {
      integrity,
      mode: 'same-origin',
      credentials: 'omit',
      cache: 'reload',
      redirect: 'error',
    })
    if (!response.ok) throw new Error('Ressource publique indisponible')
    return { href, response }
  }))
  const cache = await caches.open(await cacheName)
  await Promise.all(downloads.map(({ href, response }) => cache.put(href, response)))
}

async function activateShell() {
  const current = await cacheName
  const names = await caches.keys()
  await Promise.all(names.filter((name) => (name.startsWith(prefix) && name !== current) || name === legacyCache)
    .map((name) => caches.delete(name)))
  await self.clients.claim()
}

async function readShell(href: string) {
  const cache = await caches.open(await cacheName)
  return cache.match(href)
}

async function navigate(request: Request) {
  try {
    return await fetch(request)
  } catch {
    return (await readShell(shell)) ?? Response.error()
  }
}

self.addEventListener('install', (event) => event.waitUntil(installShell()))
self.addEventListener('activate', (event) => event.waitUntil(activateShell()))

self.addEventListener('message', (event) => {
  const client = event.source
  if (event.data?.type !== 'ACTIVATE_UPDATE' || !client || !('url' in client)) return
  const url = new URL(client.url)
  if (url.origin === origin && spaPath.test(url.pathname)) event.waitUntil(self.skipWaiting())
})

self.addEventListener('fetch', (event) => {
  const { request } = event
  const url = new URL(request.url)
  if (request.method !== 'GET' || url.origin !== origin || /^\/api(?:\/|$)/i.test(url.pathname) ||
    request.headers.has('authorization')) return

  if (request.mode === 'navigate') {
    if (spaPath.test(url.pathname)) event.respondWith(navigate(request))
    return
  }

  // Only exact build URLs can use the cache. No network response is written at runtime.
  if (assets.has(url.href)) event.respondWith(readShell(url.href).then((response) => response ?? fetch(request)))
})

export {}
