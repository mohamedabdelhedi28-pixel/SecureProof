import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { createHash, randomUUID } from 'node:crypto'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { basename, dirname, join, resolve } from 'node:path'
import { setTimeout as wait } from 'node:timers/promises'
import { servePwaFixture } from './pwaFixture.mjs'
import { reviewPreview } from './previewReview.mjs'

// API responses are intercepted in Chrome. The PWA option serves only the built frontend.
const pwa = process.argv.includes('--pwa')
const previewOnly = process.argv.includes('--preview')
const production = pwa || process.argv.includes('--production')
const fixture = pwa ? await servePwaFixture() : null
const origin = fixture?.origin ?? (production ? 'http://127.0.0.1:4173' : 'http://127.0.0.1:5173')
const chromePath = process.env.CHROME_PATH ?? 'C:/Program Files/Google/Chrome/Application/chrome.exe'
const tempRoot = resolve(tmpdir())
const profile = await mkdtemp(join(tempRoot, 'secureproof-phase3-'))
const chrome = spawn(chromePath, ['--headless=new', '--disable-extensions', '--disable-background-networking',
  '--no-first-run', '--no-default-browser-check', '--remote-debugging-port=0', '--user-data-dir=' + profile, 'about:blank'],
{ stdio: ['ignore', 'ignore', 'pipe'], windowsHide: true })

let socket
const calls = new Map()
let sequence = 0
const failures = []
const observed = { auth: 0, uploads: 0, api: 0 }
const accountEmail = 'session-test@example.test'
const testPassword = randomUUID()
const fileName = 'Rapport é + & #.pdf'
const pdf = '%PDF-1.7\n%%EOF\n'
const documentDto = {
  id: '9b24757d-1916-4393-a93d-3e92846a0974',
  filename: fileName,
  sha256: createHash('sha256').update(pdf).digest('hex'),
  sizeBytes: Buffer.byteLength(pdf),
  uploadedAt: '2026-12-07T10:15:30.123456789Z',
}
const responses = { auth: 'ok', role: 'SUBMITTER', ttl: 3600, list: 'ok', detail: 'ok', upload: 'ok' }
let activeToken = ''
let uploaded = false
let delayedList
let completeUpload

function send(method, params = {}) {
  return new Promise((resolve, reject) => {
    const id = ++sequence
    calls.set(id, { resolve, reject })
    socket.send(JSON.stringify({ id, method, params }))
  })
}

function fixtureToken(role, ttl) {
  const now = Math.floor(Date.now() / 1000)
  const payload = Buffer.from(JSON.stringify({
    sub: randomUUID(), email: accountEmail, role, iat: now - 5, exp: now + ttl, jti: randomUUID(),
  }))
  return 'v4.public.' + Buffer.concat([payload, Buffer.alloc(64)]).toString('base64url')
}

async function respond(requestId, responseCode, data, type = 'application/json', additionalHeaders = {}) {
  return send('Fetch.fulfillRequest', {
    requestId,
    responseCode,
    responseHeaders: Object.entries({ 'Content-Type': type, ...additionalHeaders }).map(([name, value]) => ({ name, value })),
    body: Buffer.from(type === 'text/html' ? data : JSON.stringify(data)).toString('base64'),
  })
}

function problem(requestId, code, headers) {
  return respond(requestId, code, {
    type: 'https://example.test/problem', title: 'Test',
    status: code, detail: 'Détail privé du test', instance: '/example',
  }, 'application/problem+json', headers)
}

async function stub({ request, requestId, networkId }) {
  const url = new URL(request.url)
  assert.equal(url.origin, origin, 'An API request must stay on the test origin')
  observed.api += 1
  const headers = Object.fromEntries(Object.entries(request.headers).map(([name, value]) => [name.toLowerCase(), value]))
  assert.ok(!headers.cookie, 'No cookie should be sent to the API')
  assert.ok(!url.pathname.endsWith('/verify'), 'Verification route must stay disconnected')
  assert.ok(request.method !== 'DELETE', 'Deletion must stay disconnected')

  if (url.pathname === '/api/auth/login' || url.pathname === '/api/auth/register') {
    observed.auth += 1
    assert.ok(request.method === 'POST' && !headers.authorization, 'Expected a public POST without a bearer header')
    assert.equal(headers['content-type'], 'application/json')
    const body = JSON.parse(request.postData ?? '{}')
    assert.ok(body.email === accountEmail && body.password === testPassword &&
      Object.keys(body).length === 2, 'Expected only the test e-mail and password')
    const mode = responses.auth
    if (mode === 'network') return send('Fetch.failRequest', { requestId, errorReason: 'InternetDisconnected' })
    if (mode === 'redirect') return respond(requestId, 307, null, 'application/json', { Location: 'https://untrusted.invalid/credentials' })
    if (mode === 'html') return respond(requestId, 200, '<!doctype html><title>Fallback</title>', 'text/html')
    if (mode === 'invalid') return respond(requestId, 200, { token: 'invalid' })
    if (typeof mode === 'number') return problem(requestId, mode, mode === 429 ? { 'Retry-After': '8' } : undefined)
    activeToken = fixtureToken(responses.role, responses.ttl)
    return respond(requestId, url.pathname.endsWith('/register') ? 201 : 200, { token: activeToken })
  }

  assert.ok(headers.authorization === 'Bearer ' + activeToken, 'Protected calls must use the current bearer header')
  if (request.method === 'GET' && url.pathname === '/api/documents') {
    const mode = responses.list
    if (mode === 'delay') {
      delayedList = () => respond(requestId, 200, [documentDto])
      return
    }
    if (mode === 'invalid') return respond(requestId, 200, [{ id: documentDto.id, sha256: 'incomplete' }])
    if (typeof mode === 'number') return problem(requestId, mode)
    return respond(requestId, 200, uploaded ? [documentDto] : [])
  }
  if (request.method === 'GET' && url.pathname === '/api/documents/' + documentDto.id) {
    if (typeof responses.detail === 'number') return problem(requestId, responses.detail)
    return respond(requestId, 200, documentDto)
  }
  if (request.method === 'POST' && url.pathname === '/api/documents') {
    observed.uploads += 1
    assert.equal(headers['content-type'], 'application/octet-stream')
    assert.equal(url.searchParams.get('filename'), fileName)
    const entries = request.postDataEntries
    const actual = request.postData ?? (entries?.length
      ? Buffer.concat(entries.map(({ bytes }) => Buffer.from(bytes ?? '', 'base64'))).toString()
      : (await send('Network.getRequestPostData', { requestId: networkId })).postData)
    assert.ok(actual === pdf, 'Expected the raw PDF, without multipart or encoding')
    if (responses.upload === 'hold') await new Promise((resolve) => { completeUpload = resolve })
    await wait(150)
    if (responses.upload === 'network') return send('Fetch.failRequest', { requestId, errorReason: 'ConnectionReset' })
    if (typeof responses.upload === 'number') return problem(requestId, responses.upload)
    uploaded = true
    return respond(requestId, 201, documentDto)
  }
  assert.fail('Unexpected request from the integrated application')
}

async function evaluate(expression) {
  const result = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true, userGesture: true })
  if (result.exceptionDetails) throw new Error('Browser evaluation failed: ' + result.exceptionDetails.text)
  return result.result.value
}

async function until(predicate, label) {
  for (let attempt = 0; attempt < 140; attempt += 1) {
    if (await predicate()) return
    if (failures.length) throw failures[0]
    await wait(50)
  }
  const actual = await evaluate('location.pathname + " (" + (document.querySelector("h1")?.textContent ?? "") + ")"')
  assert.fail('Expected browser state: ' + label + '; current page: ' + actual)
}

const serialize = JSON.stringify
const text = (value) => until(() => evaluate('document.body.innerText.includes(' + serialize(value) + ')'), value)
const path = (value) => until(() => evaluate('location.pathname === ' + serialize(value)), value)
const click = (selector) => evaluate('document.querySelector(' + serialize(selector) + ').click()')
async function button(label) {
  const control = 'Array.from(document.querySelectorAll("button")).find(e=>e.textContent.trim()===' + serialize(label) + ')'
  await until(() => evaluate('!!(' + control + ')'), label)
  await evaluate(control + '.click()')
}
async function field(selector, value, event = 'input') {
  await evaluate('(()=>{ const input=document.querySelector(' + serialize(selector) +
    '); const setter=Object.getOwnPropertyDescriptor(Object.getPrototypeOf(input),"value").set;' +
    'setter.call(input,' + serialize(value) + '); input.dispatchEvent(new Event(' + serialize(event) + ',{bubbles:true})); })()')
}
async function go(route) {
  await evaluate('history.pushState(null,"",' + serialize(route) + ');window.dispatchEvent(new PopStateEvent("popstate"))')
}

async function fillAuth(register = false) {
  await field('#email', accountEmail)
  await field('#password', testPassword)
  if (register) await field('#confirmation', testPassword)
}

async function selectPdf(signature = pdf, padding = 0) {
  const args = [signature, fileName, padding]
  await evaluate('(([content,name,size])=>{const transfer=new DataTransfer();transfer.items.add(new File([content,new Uint8Array(size)],name,{type:"application/pdf"}));' +
    'const input=document.querySelector("input[type=file]");input.files=transfer.files;input.dispatchEvent(new Event("change",{bubbles:true}));})(' +
    serialize(args) + ')')
}

async function signOut() {
  await click('button[aria-label="Ouvrir mon compte"]')
  await button('Se déconnecter')
  await path('/connexion')
}

async function signIn(destination = '/documents') {
  await text('Connexion')
  await fillAuth()
  await button('Se connecter')
  await path(destination)
}

async function clockOffset(millis) {
  await evaluate('window.actualNow ??= Date.now; Date.now=()=>window.actualNow()+' + millis)
}

async function checkSessionHardening() {
  const markup = '<b data-secureproof-test>Texte de test</b>.pdf'
  documentDto.filename = markup
  responses.role = 'SUBMITTER'
  await signIn()
  await text(markup)
  assert.ok(await evaluate('!document.querySelector("[data-secureproof-test]")'))
  await clockOffset(14 * 60 * 1000)
  await send('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Shift', code: 'ShiftLeft', windowsVirtualKeyCode: 16 })
  await send('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Shift', code: 'ShiftLeft', windowsVirtualKeyCode: 16 })
  await clockOffset(28 * 60 * 1000)
  await evaluate('window.dispatchEvent(new Event("focus"))')
  await text(markup)
  await clockOffset(29 * 60 * 1000 + 2000)
  await evaluate('window.dispatchEvent(new PointerEvent("pointerdown"));window.dispatchEvent(new Event("focus"))')
  await path('/session-expiree')
  assert.ok(await evaluate('!document.body.innerText.includes(' + serialize(markup) + ')'))
  await clockOffset(0)
  documentDto.filename = fileName

  responses.ttl = 12 * 60 * 60
  await go('/connexion')
  await clockOffset(8 * 60 * 60 * 1000 - 120_000)
  await signIn()
  await text(fileName)
  await clockOffset(8 * 60 * 60 * 1000)
  await evaluate('window.dispatchEvent(new Event("focus"))')
  await path('/session-expiree')
  await clockOffset(0)
  responses.ttl = 3600
  assert.ok(await evaluate('localStorage.length===0 && sessionStorage.length===0 && !document.cookie'))
  assert.deepEqual(await evaluate('indexedDB.databases()'), [])
  console.log('Literal HTML rendering, trusted activity, inactivity and absolute session limits, and empty private storage passed.')
}

async function checkPwa() {
  await until(() => evaluate('!!navigator.serviceWorker.controller'), 'active service worker')
  const manifest = await send('Page.getAppManifest')
  const application = JSON.parse(manifest.data)
  assert.equal(application.lang, 'fr')
  assert.equal(application.scope, '/')
  assert.equal(application.start_url, '/')
  assert.deepEqual(application.icons.map(({ sizes, purpose }) => [sizes, purpose]),
    [['192x192', 'any'], ['512x512', 'any'], ['512x512', 'maskable']])
  const installability = await send('Page.getInstallabilityErrors')
  assert.deepEqual(installability.installabilityErrors, [])
  const names = await evaluate('caches.keys()')
  assert.ok(!names.some((name) => name.startsWith('workbox-precache-v2-')))
  assert.ok(names.includes('unrelated-test-cache'))
  const active = names.filter((name) => name.startsWith('secureproof-shell-'))
  assert.equal(active.length, 1)
  const cachedPaths = async (name) => evaluate('caches.open(' + serialize(name) +
    ').then(cache=>cache.keys()).then(keys=>keys.map(key=>new URL(key.url).pathname).sort())')
  assert.deepEqual(await cachedPaths(active[0]), fixture.cachedPaths)
  assert.ok(await evaluate('document.querySelector("meta[http-equiv=Content-Security-Policy]").content.includes("worker-src \'self\'")'))

  await go('/connexion')
  await signIn()
  await go('/documents/importer')
  await text('Fichier à importer')
  await selectPdf()
  await text('Contrôle local réussi')
  responses.upload = 'hold'
  await button('Téléverser le PDF')
  await until(() => !!completeUpload, 'upload pending')
  fixture.publishUpdate()
  await evaluate('navigator.serviceWorker.getRegistration().then(registration=>registration.update())')
  await text('Attendez la fin de l’opération en cours')
  assert.ok(await evaluate('Array.from(document.querySelectorAll("button")).some(button=>' +
    'button.textContent.trim()==="Recharger pour mettre à jour" && button.disabled)'))
  await path('/documents/importer')
  completeUpload()
  responses.upload = 'ok'
  await text('Import confirmé')
  await text('Une nouvelle version est prête')
  await button('Recharger pour mettre à jour')
  await path('/connexion')
  await text('Se connecter')
  assert.ok(await evaluate('!document.body.innerText.includes(' + serialize(documentDto.sha256) + ')'))
  const updated = (await evaluate('caches.keys()')).filter((name) => name.startsWith('secureproof-shell-'))
  assert.equal(updated.length, 1)
  assert.notEqual(updated[0], active[0])
  assert.deepEqual(await cachedPaths(updated[0]), fixture.cachedPaths)

  await signIn('/documents/' + documentDto.id)
  await text(fileName)
  const uploadsBeforeOffline = observed.uploads
  fixture.setOnline(false)
  await send('Network.emulateNetworkConditions', { offline: true, latency: 0, downloadThroughput: 0, uploadThroughput: 0 })
  await text('Hors connexion.')
  await until(() => evaluate('!document.body.innerText.includes(' + serialize(fileName) + ')'), 'private view hidden')
  await send('Page.navigate', { url: origin + '/documents' })
  await text('Hors connexion.')
  await path('/connexion')
  assert.ok(await evaluate('document.querySelector("button[type=submit]").disabled'))
  const apiNavigation = await send('Page.navigate', { url: origin + '/api' })
  assert.ok(apiNavigation.errorText, 'API navigation must not open the cached SPA')
  assert.equal(observed.uploads, uploadsBeforeOffline)
  fixture.setOnline(true)
  await send('Network.emulateNetworkConditions', { offline: false, latency: 0, downloadThroughput: -1, uploadThroughput: -1 })
  console.log('Installable manifest, static-only cache, legacy cache cleanup, upload-safe updates and offline shell passed.')
}

async function connectDevTools() {
  const port = await new Promise((resolve, reject) => {
    const timeout = setTimeout(() => reject(new Error('Chrome did not provide a DevTools port')), 15_000)
    chrome.on('error', (error) => { clearTimeout(timeout); reject(error) })
    let output = ''
    chrome.stderr.on('data', (chunk) => {
      output = (output + chunk).slice(-2048)
      const match = /DevTools listening on ws:\/\/127\.0\.0\.1:(\d+)/.exec(output)
      if (match) { clearTimeout(timeout); resolve(match[1]) }
    })
  })
  const tabs = await (await fetch('http://127.0.0.1:' + port + '/json/list')).json()
  socket = new WebSocket(tabs.find(({ type }) => type === 'page').webSocketDebuggerUrl)
  await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject })
  socket.onmessage = ({ data }) => {
    const response = JSON.parse(data)
    if (response.id) {
      const call = calls.get(response.id)
      calls.delete(response.id)
      if (response.error) call?.reject(new Error(response.error.message))
      else call?.resolve(response.result)
    } else if (response.method === 'Fetch.requestPaused') {
      void stub(response.params).catch(async (error) => {
        // Strict Mode and route changes can abort a GET before Chrome accepts its queued response.
        if (error.message === 'Invalid InterceptionId.') return
        failures.push(error)
        try { await send('Fetch.failRequest', { requestId: response.params.requestId, errorReason: 'Aborted' }) } catch {}
      })
    } else if (response.method === 'Runtime.exceptionThrown') {
      failures.push(new Error('Unhandled browser exception'))
    }
  }
  for (const domain of ['Page', 'Runtime', 'Network']) await send(domain + '.enable')
  await send('Fetch.enable', { patterns: [{ urlPattern: '*/api/*' }, { urlPattern: 'https://untrusted.invalid/*' }] })
}

async function checkClient() {
  if (fixture) {
    await send('Page.navigate', { url: origin + '/seed-test-caches' })
    await until(() => evaluate('document.title === "Test local"'), 'local cache test setup')
    await evaluate('Promise.all([caches.open("workbox-precache-v2-"+location.origin+"/").then(cache=>' +
      'cache.put("/api/documents", new Response("synthetic"))),caches.open("unrelated-test-cache")])')
  }
  await send('Page.navigate', { url: origin + '/documents/importer' })
  await path('/connexion')
  await text('Connexion')
  if (!production) assert.ok(await evaluate(`import('/src/services/apiBase.ts').then(({ resolveApiBase: base }) =>
    base(undefined, location.origin, true) === location.origin + '/api' &&
    base('https://api.secureproof.me/api/', 'https://www.secureproof.me', false) === 'https://api.secureproof.me/api' &&
    base('https://untrusted.invalid/api', location.origin, true) === null &&
    base('//untrusted.invalid/api', location.origin, true) === null &&
    base('http://api.secureproof.me/api', location.origin, true) === null &&
    base('http://127.0.0.1:8080/api', location.origin, false) === null)`))
  await fillAuth()
  const authFailures = [
    [401, 'Adresse e-mail ou mot de passe incorrect.'],
    [400, 'Le serveur a rejeté les données saisies.'],
    [429, 'Réessayez dans 8 s.'],
    [503, 'momentanément indisponible.'],
    ['network', 'Impossible de joindre le service SecureProof.'],
    ['redirect', 'Impossible de joindre le service SecureProof.'],
    ['html', 'Le serveur a envoyé une réponse inattendue.'],
    ['invalid', 'Le serveur a envoyé une réponse inattendue.'],
  ]
  for (const [mode, expected] of authFailures) {
    responses.auth = mode
    const count = observed.auth
    await button('Se connecter')
    await until(() => observed.auth === count + 1, 'one authentication request')
    await text(expected)
    await until(() => evaluate('document.querySelector("form").getAttribute("aria-busy")==="false"'), 'authentication settled')
    assert.ok(!(await evaluate('document.body.innerText.includes("Détail privé du test")')))
  }
  responses.auth = 'ok'
  await button('Se connecter')
  await path('/documents/importer')
  await text('Fichier à importer')
  await selectPdf('not a PDF')
  await text('La signature du fichier ne correspond pas à un PDF.')
  await selectPdf('%PDF-', 20 * 1024 * 1024 - 4)
  await text('Le fichier dépasse la limite de 20 Mio.')
  await selectPdf('%PDF-', 20 * 1024 * 1024 - 5)
  await text('Contrôle local réussi')
  assert.equal(observed.uploads, 0)
  await selectPdf()
  await text('Contrôle local réussi')
  for (const [code, expected] of [[413, 'Le fichier dépasse la taille acceptée'], [415, 'Le format envoyé n’est pas accepté']]) {
    responses.upload = code
    await button('Téléverser le PDF')
    await text(expected)
  }
  const before = observed.uploads
  responses.upload = 'ok'
  await evaluate('document.querySelector("form").requestSubmit();document.querySelector("form").requestSubmit()')
  await path('/documents/' + documentDto.id)
  await text('Import confirmé')
  await text(documentDto.sha256)
  await text(documentDto.id)
  assert.equal(observed.uploads, before + 1)
  await go('/documents')
  await text('1 PDF')
  await field('input[type=search]', 'rapport')
  await text(fileName)
  await go('/verification')
  await text('La comparaison avec une référence et le verdict nécessitent le moteur de vérification.')
  await go('/administration/audit')
  await text('Accès refusé')

  for (const code of [403, 404]) {
    await go('/tableau-de-bord')
    await text('Documents importés')
    responses.detail = code
    await go('/documents/' + documentDto.id)
    await text('Ce document est introuvable ou votre accès n’est pas disponible.')
  }
  responses.detail = 'ok'
  responses.list = 'invalid'
  await go('/documents')
  await text('Le serveur a envoyé une réponse inattendue.')
  responses.list = 'ok'
  await button('Réessayer')
  await text(fileName)
  await go('/documents/importer')
  await text('Fichier à importer')
  await selectPdf()
  await text('Contrôle local réussi')
  responses.upload = 'network'
  await button('Téléverser le PDF')
  await text('Import non confirmé')
  assert.ok(await evaluate('document.querySelector("button[type=submit]").disabled'), 'Uncertain upload must not be retried automatically')
  await go('/tableau-de-bord')
  await text('Documents importés')
  responses.list = 401
  await go('/documents')
  await path('/session-expiree')
  await text('Session expirée')
  assert.ok(!(await evaluate('document.body.innerText.includes(' + serialize(fileName) + ')')))
  console.log('Bearer sign-in, normalized failures, document list/detail, PDF upload and duplicate protection passed.')

  await go('/inscription')
  await text('Confirmer le mot de passe')
  await fillAuth(true)
  responses.auth = 409
  await button('Créer le compte')
  await text('Impossible de créer ce compte avec cette adresse.')
  responses.auth = 'ok'
  responses.list = 'ok'
  responses.ttl = 3
  await button('Créer le compte')
  await path('/documents')
  await text(fileName)
  await path('/session-expiree')
  console.log('Registration conflict, successful registration and timed session expiry passed.')

  responses.ttl = 3600
  responses.role = 'ADMIN'
  await go('/connexion')
  await text('Connexion')
  await fillAuth()
  await button('Se connecter')
  await path('/tableau-de-bord')
  await text('Journal d’audit')
  await go('/documents/' + documentDto.id)
  await text('La suppression est désactivée')
  responses.list = 'delay'
  await go('/documents')
  await until(() => !!delayedList, 'delayed document request')
  await signOut()
  try { await delayedList() } catch { /* Browser may already have canceled this request. */ }
  assert.ok(!(await evaluate('document.body.innerText.includes(' + serialize(fileName) + ')')))

  responses.role = 'VERIFIER'
  responses.list = 'ok'
  await evaluate('history.replaceState({usr:{returnPath:"//untrusted.invalid"},key:"default",idx:0},"","/connexion");' +
    'window.dispatchEvent(new PopStateEvent("popstate"))')
  await text('Connexion')
  await fillAuth()
  await button('Se connecter')
  await path('/tableau-de-bord')
  await text('Accès aux fiches autorisées')
  await go('/documents')
  await text('Accès refusé')
  await go('/documents/' + documentDto.id)
  await text(documentDto.sha256)
  await signOut()
  await send('Page.navigate', { url: origin + '/documents/' + documentDto.id })
  await path('/connexion')
  await signIn('/documents/' + documentDto.id)
  await text(documentDto.sha256)
  await signOut()
  assert.ok(await evaluate('localStorage.length === 0 && sessionStorage.length === 0'))
  console.log('Role restrictions, safe return navigation, logout and stale-response protection passed.')

  await checkSessionHardening()
  if (fixture) await checkPwa()

  const beforePreview = observed.api
  await send('Page.navigate', { url: origin + '/atelier.html' })
  if (production) {
    await text('Page introuvable')
    assert.ok(await evaluate('!document.querySelector(".preview-control")'))
    console.log('The production build did not provide the preview entry.')
  } else {
    await text('Données synthétiques')
    await text('Rapport d’audit interne.pdf')
    for (const [role, expected] of [['DESTINATAIRE', 'Mes copies'], ['ANALYSTE', 'Investigations'], ['ADMIN', 'Journal d’audit'], ['EMETTEUR', 'Mes documents']]) {
      await field('select[aria-label="Rôle de l’aperçu"]', role, 'change')
      await text(expected)
    }
    console.log('The standalone preview remained active for all four roles and made no API calls.')
  }
  assert.equal(observed.api, beforePreview)
  assert.deepEqual(failures, [])
}

try {
  await connectDevTools()
  if (previewOnly) {
    await reviewPreview({ origin, send, evaluate, until, text, field, click, button })
    assert.equal(observed.api, 0)
    assert.deepEqual(failures, [])
  } else {
    await checkClient()
  }
} finally {
  socket?.close()
  chrome.kill()
  await new Promise((resolve) => {
    if (chrome.exitCode !== null) resolve()
    else chrome.once('close', resolve)
  })
  if (dirname(profile) === tempRoot && basename(profile).startsWith('secureproof-phase3-')) {
    await rm(profile, { recursive: true, force: true, maxRetries: 3 }).catch(() => {})
  }
  await fixture?.close()
}
