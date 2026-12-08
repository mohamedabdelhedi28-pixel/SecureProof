import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { randomUUID } from 'node:crypto'
import { mkdir, mkdtemp, readdir, readFile, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { basename, dirname, join, resolve } from 'node:path'
import { setTimeout as wait } from 'node:timers/promises'
import { servePwaFixture } from './pwaFixture.mjs'
import { reviewPreview } from './previewReview.mjs'
import { cookieFixture, emailFor, fileName, hash, ids, pdf, testPassword } from './cookieApiFixture.mjs'

// API responses are intercepted in Chrome. The PWA option serves only the built frontend.
const pwa = process.argv.includes('--pwa')
const previewOnly = process.argv.includes('--preview')
const production = pwa || process.argv.includes('--production')
const fixture = pwa ? await servePwaFixture() : null
const origin = fixture?.origin ?? (production ? 'http://localhost:4173' : 'http://localhost:5173')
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
function send(method, params = {}) {
  return new Promise((resolve, reject) => {
    const id = ++sequence
    calls.set(id, { resolve, reject })
    socket.send(JSON.stringify({ id, method, params }))
  })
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

async function selectPdf(signature = pdf, padding = 0) {
  const args = [signature, fileName, padding]
  await evaluate('(([content,name,size])=>{const transfer=new DataTransfer();transfer.items.add(new File([content,new Uint8Array(size)],name,{type:"application/pdf"}));' +
    'const input=document.querySelector("input[type=file]");input.files=transfer.files;input.dispatchEvent(new Event("change",{bubbles:true}));})(' +
    serialize(args) + ')')
}


const server = cookieFixture(origin, send)
const stub = server.stub
const callsTo = (path, method) => server.state.requests.filter((request) => request.path === path && request.method === method).length
const downloads = join(profile, 'received')

async function signIn(role = 'EMETTEUR', destination = role === 'EMETTEUR' ? '/documents' : '/tableau-de-bord') {
  await text('Connexion')
  await field('#email', emailFor(role))
  await field('#password', testPassword)
  await button('Se connecter')
  await path(destination)
}

async function requestLogout() {
  await click('button[aria-label="Ouvrir mon compte"]')
  await button('Se déconnecter')
}

async function signOut() {
  await requestLogout()
  await path('/connexion')
  await text('Se connecter')
}

async function getCookie() {
  const result = await send('Network.getCookies', { urls: [origin] })
  return result.cookies.find((cookie) => cookie.name === '__Host-sp_session')
}

async function checkDownload(label, count) {
  const directory = join(downloads, String(count))
  await send('Page.setDownloadBehavior', { behavior: 'allow', downloadPath: directory })
  await button(label)
  await until(async () => {
    const files = (await readdir(directory).catch(() => [])).filter((file) => file.endsWith('.pdf'))
    if (files.length !== 1) return false
    assert.equal(await readFile(join(directory, files[0]), 'utf8'), pdf)
    return true
  }, 'PDF downloaded from the fixture')
}

async function checkResponsive() {
  const captureDirectory = process.env.SECUREPROOF_CAPTURE_DIR
  for (const width of [1440, 768, 390, 320]) {
    await send('Emulation.setDeviceMetricsOverride', { width, height: 900, deviceScaleFactor: 1, mobile: false })
    await evaluate('new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))')
    assert.ok(await evaluate('document.documentElement.scrollWidth <= innerWidth + 1'),
      'Workspace must fit at ' + width + ' px: ' + await evaluate('location.pathname'))
    if (captureDirectory && (width === 1440 || width === 390)) {
      const route = (await evaluate('location.pathname')).replace(/[^a-z0-9-]+/gi, '-').slice(1)
      await mkdir(captureDirectory, { recursive: true })
      const screenshot = await send('Page.captureScreenshot', { format: 'png' })
      await writeFile(join(captureDirectory, 'integrated-' + width + '-' + route + '.png'), Buffer.from(screenshot.data, 'base64'))
    }
  }
  await send('Emulation.clearDeviceMetricsOverride')
}

async function authRegression() {
  server.state.meMode = 'delay'
  await send('Page.navigate', { url: origin + '/documents/' + ids.document })
  await until(() => !!server.state.releaseMe, 'session restoration started')
  await path('/documents/' + ids.document)
  assert.equal(callsTo('/documents/' + ids.document, 'GET'), 0)
  assert.ok(await evaluate('!document.querySelector("#password")'))
  server.state.meMode = 'ok'
  server.state.releaseMe()
  await path('/connexion')

  for (const [mode, message] of [[401, 'Adresse e-mail ou mot de passe incorrect.'],
    ['invalid', 'réponse inattendue'], ['redirect', 'Impossible de joindre']]) {
    server.state.loginMode = mode
    await field('#email', emailFor('EMETTEUR'))
    await field('#password', testPassword)
    await button('Se connecter')
    await text(message)
    assert.ok(await evaluate('!document.body.innerText.includes("Détail privé du test")'))
  }
  server.state.loginMode = 'ok'
  await signIn('EMETTEUR', '/documents/' + ids.document)
  await text(fileName)
  const cookie = await getCookie()
  assert.ok(cookie?.httpOnly && cookie.secure && cookie.sameSite === 'Strict' && cookie.path === '/')
  assert.ok(await evaluate('!document.cookie && !localStorage.length && !sessionStorage.length'))
  assert.deepEqual(await evaluate('indexedDB.databases()'), [])
  assert.ok(await evaluate('!document.body.innerText.includes("UUID stéganographique")'))
  await send('Page.reload')
  await path('/documents/' + ids.document)
  await text(fileName)
  assert.equal(callsTo('/auth/login', 'POST'), 4)

  server.state.rotate = randomUUID()
  await go('/tableau-de-bord')
  await text('Distributions actives')
  await until(async () => (await getCookie())?.value === server.getCookie(), 'renewed cookie')
  server.state.rotate = false
  assert.notEqual(server.getCookie(), cookie.value)

  server.state.logoutMode = 'network'
  await requestLogout()
  await text('Déconnexion non confirmée')
  await path('/tableau-de-bord')
  assert.ok(await getCookie())
  server.state.logoutMode = 'ok'
  await button('Réessayer la déconnexion')
  await path('/connexion')
  assert.equal(await getCookie(), undefined)

  await signIn()
  const markup = '<b data-fixture-html>Exemple</b>.pdf'
  server.state.filename = markup
  await go('/documents/' + ids.document)
  await text(markup)
  assert.ok(await evaluate('!document.querySelector("[data-fixture-html]")'))
  await evaluate('window.fixtureNow=Date.now;Date.now=()=>window.fixtureNow()+16*60*1000;window.dispatchEvent(new PageTransitionEvent("pageshow"))')
  await path('/session-expiree')
  assert.ok(await evaluate('!document.body.innerText.includes(' + serialize(markup) + ')'))
  await evaluate('Date.now=window.fixtureNow')
  server.state.filename = fileName
  await go('/connexion')
  await signIn()
  server.expire()
  await go('/documents/' + ids.document)
  await path('/session-expiree')
  await go('/connexion')
  console.log('Cookie flags, session restoration and renewal, 401, inactivity, failed and confirmed logout, and safe rendering passed.')
}

async function issuerRegression() {
  await signIn()
  await text(fileName)
  await button('Protégés')
  await text(fileName)
  await go('/documents/importer')
  await text('Fichier à importer')
  await selectPdf('NOTPDF')
  await text('signature')
  await selectPdf()
  await text('Contrôle local réussi')
  const before = callsTo('/documents', 'POST')
  await button('Téléverser le PDF')
  await until(() => callsTo('/documents', 'POST') === before + 1, 'document upload')
  await text('Import confirmé')
  assert.equal(callsTo('/documents', 'POST'), before + 1)
  await text('PDFSTEG')
  await checkResponsive()
  await checkDownload('Télécharger la version protégée', 1)

  for (const [status, label] of [['INTACT', 'Intègre'], ['MODIFIED', 'Modifié'],
    ['UNKNOWN_ID', 'Identifiant inconnu'], ['NOT_EXTRACTABLE', 'Non extractible']]) {
    server.state.verificationStatus = status
    await go('/verification?document=' + ids.document)
    await text('Historique des vérifications')
    await selectPdf()
    await text('Contrôle local réussi')
    await button('Vérifier le PDF')
    await text('Résultat de la vérification')
    await text(label)
    if (status === 'UNKNOWN_ID') assert.ok(await evaluate('!document.body.innerText.includes("Document de référence ·")'))
    await button('Vérifier un autre PDF')
  }
  for (const [code, message] of [[400, 'a refusé le PDF'], [403, 'pas autorisé'], [404, 'indisponible'], [409, 'conflit'],
    [413, 'dépasse la taille'], [415, 'format envoyé'], [422, 'moteur a refusé'], [429, '8 s.'], [503, '8 s.']]) {
    server.state.verificationMode = code
    await go('/documents')
    await path('/documents')
    await go('/verification')
    await text('PDF à vérifier')
    await selectPdf()
    await text('Contrôle local réussi')
    await button('Vérifier le PDF')
    await text(message)
    if (code === 429 || code === 503) assert.ok(await evaluate('document.querySelector("button[type=submit]").disabled'))
    assert.ok(await evaluate('!document.body.innerText.includes("Détail privé du test")'))
  }
  server.state.verificationMode = 'ok'

  await go('/distributions/nouvelle?document=' + ids.document)
  await text(emailFor('DESTINATAIRE'))
  await click('input[type=checkbox]')
  await button('Créer les copies')
  await path('/distributions')
  await text('Historique du document')
  await go('/distributions/' + ids.distribution + '?document=' + ids.document)
  await text('SHA-256 de la copie')
  await checkResponsive()
  assert.ok(await evaluate('!document.body.innerText.includes("fixture-fingerprint")'))
  server.state.requireRecent = true
  server.state.recent = false
  await button('Révoquer l’accès')
  await text('copies déjà téléchargées')
  await click('dialog button.button-danger')
  await text('Connexion récente requise')
  await path('/distributions/' + ids.distribution)
  await field('#reauth-password', testPassword)
  await button('Confirmer et poursuivre')
  await text('Accès révoqué')
  assert.equal(callsTo('/distributions/' + ids.distribution + '/revoke', 'POST'), 2)
  server.state.requireRecent = false

  server.state.listMode = 'delay'
  await go('/documents')
  await until(() => !!server.state.releaseList, 'pending document list')
  await signOut()
  server.state.listMode = 'ok'
  server.state.releaseList()
  await signIn('DESTINATAIRE')
  await text('Copies attribuées')
  assert.ok(await evaluate('!document.body.innerText.includes(' + serialize(fileName) + ')'))
  console.log('Document import, protected download, all verdicts, API errors, distribution creation, reauthentication and stale cancellation passed.')
}

async function recipientRegression() {
  await go('/documents')
  await path('/acces-refuse')
  server.state.copiesRevoked = false
  await go('/copies/' + ids.distribution)
  await text('Télécharger ma copie')
  await checkResponsive()
  assert.ok(await evaluate('!document.body.innerText.includes("Fingerprint") && !document.body.innerText.includes("SHA-256")'))
  await checkDownload('Télécharger ma copie', 2)
  server.state.revokedOnDownload = true
  await button('Télécharger ma copie')
  await text('Cette copie ne peut plus être téléchargée.')
  await signOut()
}

async function investigationRegression() {
  await signIn('ANALYSTE')
  await text('Attributions probables')
  await go('/investigations/nouvelle')
  await text('Fichier suspect')
  await field('#analysis-document', ids.document)
  await selectPdf()
  await text('Contrôle local réussi')
  await button('Lancer l’investigation')
  await text('L’examen est partiel')
  await text('60 bits concordants')
  await checkResponsive()
  await text('Probable')
  await go('/investigations/' + ids.analysis + '/rapport')
  await text('Télécharger le rapport PDF')
  await checkDownload('Télécharger le rapport PDF', 3)
  await go('/investigations')
  await text(ids.analysis)
  await signOut()
}

async function administrationRegression() {
  await signIn('ADMIN')
  await text('Comptes actifs')
  await go('/administration/utilisateurs/' + ids.ADMIN)
  await text('Vous ne pouvez pas modifier votre propre rôle')
  await go('/administration/utilisateurs/nouveau')
  await text('Créer un utilisateur')
  await field('#account-email', 'other@example.test')
  await field('#account-password', testPassword)
  await button('Créer le compte')
  await path('/administration/utilisateurs/' + ids.account)
  await text('other@example.test')
  server.state.requireRecent = true
  server.state.recent = false
  await field('#account-role', 'ANALYSTE', 'change')
  await button('Changer le rôle')
  await button('Confirmer')
  await text('Connexion récente requise')
  await field('#reauth-password', testPassword)
  await button('Confirmer et poursuivre')
  await text('Analyste de sécurité · Compte actif')
  await button('Désactiver le compte')
  await button('Confirmer')
  await text('Compte désactivé')
  await button('Activer le compte')
  await button('Confirmer')
  await text('Analyste de sécurité · Compte actif')
  server.state.requireRecent = false
  await go('/administration/audit')
  await text('Vérifier la chaîne d’audit')
  await field('#audit-type', 'DOCUMENT_UPLOAD', 'change')
  await field('#audit-actor', ids.EMETTEUR)
  await field('#audit-search', 'Import')
  await button('Appliquer les filtres')
  await until(() => server.state.requests.some((request) => request.path === '/admin/audit' &&
    request.query.type === 'DOCUMENT_UPLOAD' && request.query.actor === ids.EMETTEUR && request.query.q === 'Import'), 'audit filters')
  await button('Détail')
  await text('Import de test')
  await checkResponsive()
  await button('Fermer le détail')
  await click('button[aria-label="Page suivante"]')
  await until(() => server.state.requests.some((request) => request.path === '/admin/audit' && request.query.offset === '20'), 'audit pagination')
  await button('Vérifier la chaîne d’audit')
  await text('Le serveur confirme l’intégrité de la chaîne.')
  await go('/documents/' + ids.document)
  await text('Supprimer le document')
  await button('Supprimer le document')
  await click('dialog button.button-danger')
  await path('/documents')
  assert.ok(server.state.deleted)
  await signOut()
  console.log('Recipient PDF and 410, investigation and PDF report, account creation and state changes, audit filter/pagination/HMAC, and admin deletion passed.')
}

async function checkClient() {
  if (pwa) {
    await send('Page.navigate', { url: origin + '/seed-test-caches' })
    await until(() => evaluate('document.title === "Test local"'), 'cache test setup')
    await evaluate('Promise.all([caches.open("workbox-precache-v2-"+location.origin+"/"),caches.open("unrelated-test-cache")])')
    await send('Page.navigate', { url: origin + '/connexion' })
    await checkPwa()
  } else {
    await authRegression()
    await issuerRegression()
    await recipientRegression()
    await investigationRegression()
    await administrationRegression()
  }
}

async function checkPreview() {
  const count = server.state.requests.length
  await send('Page.navigate', { url: origin + '/atelier.html' })
  if (production) {
    await text('Page introuvable')
    assert.ok(await evaluate('!document.querySelector(".preview-control")'))
  } else {
    await text('Données synthétiques')
    for (const [role, expected] of [['DESTINATAIRE', 'Mes copies'], ['ANALYSTE', 'Investigations'], ['ADMIN', 'Journal d’audit'], ['EMETTEUR', 'Mes documents']]) {
      await field('select[aria-label="Rôle de l’aperçu"]', role, 'change')
      await text(expected)
    }
  }
  // Production initialization may probe /me on a fresh SPA navigation.
  assert.ok(server.state.requests.slice(count).every((request) => production && request.path === '/auth/me'))
  assert.deepEqual(failures, [])
  console.log(production ? 'Production preview entry excluded.' : 'Four-role development preview made no API requests.')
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
  server.state.uploadMode = 'hold'
  await button('Téléverser le PDF')
  await until(() => !!server.state.releaseUpload, 'upload pending')
  fixture.publishUpdate()
  await evaluate('navigator.serviceWorker.getRegistration().then(registration=>registration.update())')
  await text('Attendez la fin de l’opération en cours')
  assert.ok(await evaluate('Array.from(document.querySelectorAll("button")).some(button=>' +
    'button.textContent.trim()==="Recharger pour mettre à jour" && button.disabled)'))
  await path('/documents/importer')
  server.state.releaseUpload()
  server.state.uploadMode = 'ok'
  await text('Import confirmé')
  await text('Une nouvelle version est prête')
  await button('Recharger pour mettre à jour')
  await path('/documents/' + ids.document)
  await text(fileName)
  assert.ok(await evaluate('!document.cookie && localStorage.length === 0 && sessionStorage.length === 0'))
  const updated = (await evaluate('caches.keys()')).filter((name) => name.startsWith('secureproof-shell-'))
  assert.equal(updated.length, 1)
  assert.notEqual(updated[0], active[0])
  assert.deepEqual(await cachedPaths(updated[0]), fixture.cachedPaths)

  const uploadsBeforeOffline = callsTo('/documents', 'POST')
  fixture.setOnline(false)
  await send('Network.emulateNetworkConditions', { offline: true, latency: 0, downloadThroughput: 0, uploadThroughput: 0 })
  await text('Hors connexion.')
  await until(() => evaluate('!document.body.innerText.includes(' + serialize(fileName) + ')'), 'private view hidden')
  await send('Page.navigate', { url: origin + '/documents' })
  await text('Hors connexion.')
  await path('/documents')
  assert.ok(await evaluate('!document.body.innerText.includes(' + serialize(fileName) + ')'))
  assert.ok(await evaluate('!document.querySelector("button[type=submit]")'))
  const apiNavigation = await send('Page.navigate', { url: origin + '/api' })
  assert.ok(apiNavigation.errorText, 'API navigation must not open the cached SPA')
  assert.equal(callsTo('/documents', 'POST'), uploadsBeforeOffline)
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

try {
  await connectDevTools()
  if (previewOnly) {
    await reviewPreview({ origin, send, evaluate, until, text, field, click, button })
    assert.equal(server.state.requests.length, 0)
    assert.deepEqual(failures, [])
  } else {
    await checkClient()
    await checkPreview()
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
