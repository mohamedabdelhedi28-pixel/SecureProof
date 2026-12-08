import assert from 'node:assert/strict'
import { createHash, randomUUID } from 'node:crypto'
import { setTimeout as wait } from 'node:timers/promises'

export const pdf = '%PDF-1.7\n%%EOF\n'
export const fileName = 'Rapport é + & #.pdf'
export const testPassword = randomUUID()
export const hash = createHash('sha256').update(pdf).digest('hex')
export const ids = {
  document: '9b24757d-1916-4393-a93d-3e92846a0974',
  distribution: '1b24757d-1916-4393-a93d-3e92846a0974',
  analysis: '2b24757d-1916-4393-a93d-3e92846a0974',
  verification: '3b24757d-1916-4393-a93d-3e92846a0974',
  EMETTEUR: '4b24757d-1916-4393-a93d-3e92846a0974',
  DESTINATAIRE: '5b24757d-1916-4393-a93d-3e92846a0974',
  ANALYSTE: '6b24757d-1916-4393-a93d-3e92846a0974',
  ADMIN: '7b24757d-1916-4393-a93d-3e92846a0974',
  account: '8b24757d-1916-4393-a93d-3e92846a0974',
}
const date = '2026-12-07T10:15:30.123456789Z'
export const emailFor = (role) => role.toLowerCase() + '@example.test'
const user = (role) => ({ id: ids[role], email: emailFor(role), role, enabled: true, createdAt: date })

export function cookieFixture(origin, send) {
  let session = null
  let cookie = null
  const state = {
    requests: [], uploaded: true, filename: fileName, uploadMode: 'ok', copiesRevoked: false, meMode: 'ok',
    logoutMode: 'ok', loginMode: 'ok', verificationMode: 'ok', verificationStatus: 'INTACT', listMode: 'ok',
    requireRecent: false, revokedOnDownload: false, rotate: false, recent: false,
  }
  const extraAccount = { ...user('EMETTEUR'), id: ids.account, email: 'other@example.test' }
  const doc = () => ({ id: ids.document, filename: state.filename, sha256: hash, sizeBytes: Buffer.byteLength(pdf),
    uploadedAt: date, protected: true, protectedSha256: hash, techniques: ['PDFSTEG', 'OPAC'] })
  const ver = () => ({ id: ids.verification, status: state.verificationStatus, submittedSha256: hash, verifiedAt: date })
  const distribution = () => ({
    id: ids.distribution, documentId: ids.document, recipientId: ids.DESTINATAIRE, recipientEmail: emailFor('DESTINATAIRE'),
    distributedAt: date, active: !state.copiesRevoked, ...(state.copiesRevoked ? { revokedAt: date } : {}),
    downloads: 2, copySha256: hash, referenceIntegrity: true,
    ...(session?.user.role === 'EMETTEUR' ? {} : { fingerprintId: 'fixture-fingerprint' }),
  })
  const analysis = { id: ids.analysis, analyzedAt: date, performedBy: ids.ANALYSTE, documentId: ids.document,
    distributionId: ids.distribution, submittedSha256: hash, integrityStatus: 'MODIFIED', confidence: 'PROBABLE',
    reportSha256: hash, recordIntegrity: true }
  const indicators = {
    EMETTEUR: { documents: 1, protectedDocuments: 1, activeDistributions: 1, revokedDistributions: 0, downloads: 2 },
    DESTINATAIRE: { copies: 1, activeCopies: 1, revokedCopies: 0, downloads: 2 },
    ANALYSTE: { analyses: 1, confirmedAttributions: 0, probableAttributions: 1, inconclusiveAttributions: 0 },
    ADMIN: { documents: 1, activeAccounts: 4, disabledAccounts: 0, auditEvents: 21, accessDeniedLast24h: 2 },
  }

  async function reply(requestId, status, data, type = 'application/json', additionalHeaders = {}) {
    return send('Fetch.fulfillRequest', {
      requestId, responseCode: status,
      responseHeaders: Object.entries({ 'Content-Type': type, 'Cache-Control': 'no-store', ...additionalHeaders })
        .map(([name, value]) => ({ name, value })),
      body: status === 204 ? '' : Buffer.from(type.includes('json') ? JSON.stringify(data) : data).toString('base64'),
    })
  }

  function problem(id, code, slug = 'request-failed', headers) {
    return reply(id, code, { type: 'https://secureproof.me/errors/' + slug, status: code, detail: 'Détail privé du test' },
      'application/problem+json', headers)
  }

  function setCookie() {
    return { 'Set-Cookie': '__Host-sp_session=' + (cookie ?? '') + '; Path=/; Secure; HttpOnly; SameSite=Strict; Max-Age=' + (cookie ? 1800 : 0) }
  }

  function failure(requestId, mode) {
    if (mode === 'network') return send('Fetch.failRequest', { requestId, errorReason: 'ConnectionReset' })
    if (mode === 'redirect') return reply(requestId, 307, null, 'application/json', { Location: 'https://untrusted.invalid/credentials' })
    if (mode === 'invalid') return reply(requestId, 200, { unusable: true })
    if (typeof mode === 'number') return problem(requestId, mode, 'request-failed', mode === 429 || mode === 503 ? { 'Retry-After': '8' } : undefined)
  }

  async function stub({ request, requestId, networkId }) {
    const url = new URL(request.url)
    assert.equal(url.origin, origin, 'API request stayed on the test origin')
    const path = url.pathname.slice('/api'.length)
    const method = request.method
    const headers = Object.fromEntries(Object.entries(request.headers).map(([name, value]) => [name.toLowerCase(), value]))
    state.requests.push({ path, method, query: Object.fromEntries(url.searchParams) })
    assert.equal(headers.authorization, undefined)
    assert.notEqual(path, '/auth/register')

    if (path === '/auth/login') {
      assert.equal(method, 'POST')
      assert.equal(headers['x-csrf-token'], undefined)
      if (state.loginMode !== 'ok') return failure(requestId, state.loginMode)
      const body = JSON.parse(request.postData)
      const role = Object.keys(indicators).find((key) => emailFor(key) === body.email)
      assert.ok(role && body.password === testPassword)
      state.recent = true
      session = { user: user(role), csrfToken: randomUUID() }
      cookie = randomUUID()
      return reply(requestId, 200, session, 'application/json', setCookie())
    }

    if (path === '/auth/me') {
      assert.equal(method, 'GET')
      assert.equal(headers['x-csrf-token'], undefined)
      if (state.meMode === 'delay') await new Promise((resolve) => { state.releaseMe = resolve })
      else if (state.meMode !== 'ok') return failure(requestId, state.meMode)
      return session ? reply(requestId, 200, session) : problem(requestId, 401, 'unauthorized')
    }

    if (!session) return problem(requestId, 401, 'unauthorized')
    if (method === 'GET') assert.equal(headers['x-csrf-token'], undefined)
    else assert.equal(headers['x-csrf-token'], session.csrfToken, 'Unsafe requests must use the current in-memory CSRF token')
    const role = session.user.role

    if (path === '/auth/logout') {
      if (state.logoutMode !== 'ok') return failure(requestId, state.logoutMode)
      session = null
      cookie = null
      return reply(requestId, 204, null, 'application/json', setCookie())
    }
    if (path === '/dashboard' && method === 'GET') {
      if (state.rotate) cookie = state.rotate
      return reply(requestId, 200, { role, indicators: indicators[role] }, 'application/json', state.rotate ? setCookie() : {})
    }
    async function assertPdf() {
      assert.equal(headers['content-type'], 'application/pdf')
      const actual = request.postData ?? (request.postDataEntries?.length
        ? Buffer.concat(request.postDataEntries.map(({ bytes }) => Buffer.from(bytes ?? '', 'base64'))).toString()
        : (await send('Network.getRequestPostData', { requestId: networkId })).postData)
      assert.equal(actual, pdf)
    }
    const documentPath = '/documents/' + ids.document
    if (path === '/documents' && method === 'GET') {
      assert.ok(role === 'EMETTEUR' || role === 'ADMIN')
      if (state.listMode === 'delay') await new Promise((resolve) => { state.releaseList = resolve })
      else if (state.listMode !== 'ok') return failure(requestId, state.listMode)
      return reply(requestId, 200, state.uploaded ? [doc()] : [])
    }
    if (path === '/documents' && method === 'POST') {
      assert.ok(role === 'EMETTEUR' || role === 'ADMIN')
      assert.equal(url.searchParams.get('filename'), fileName)
      await assertPdf()
      if (state.uploadMode === 'hold') await new Promise((resolve) => { state.releaseUpload = resolve })
      else if (state.uploadMode !== 'ok') return failure(requestId, state.uploadMode)
      await wait(80)
      state.uploaded = true
      return reply(requestId, 201, doc())
    }
    if (path === documentPath && method === 'GET') return reply(requestId, 200, doc())
    if (path === documentPath && method === 'DELETE') {
      assert.equal(role, 'ADMIN')
      state.deleted = true
      return reply(requestId, 204, null)
    }
    if (path === documentPath + '/protected') return reply(requestId, 200, pdf, 'application/pdf')
    if (path === documentPath + '/verifications') return reply(requestId, 200, [{ ...ver(), performedBy: session.user.id, distributionId: '' }])
    if (path === '/verifications' && method === 'POST') {
      await assertPdf()
      if (state.verificationMode !== 'ok') return failure(requestId, state.verificationMode)
      return reply(requestId, 200, { ...ver(), techniquesFound: ['OPAC'], referenceIntegrity: true,
        ...(state.verificationStatus === 'UNKNOWN_ID' ? {} : { document: { id: ids.document, filename: state.filename, uploadedAt: date } }) })
    }
    if (path === '/recipients') return reply(requestId, 200, [user('DESTINATAIRE')])
    if (path === documentPath + '/distributions') {
      if (method === 'POST') {
        assert.deepEqual(JSON.parse(request.postData), { recipientIds: [ids.DESTINATAIRE] })
        return reply(requestId, 201, [distribution()])
      }
      return reply(requestId, 200, [distribution()])
    }
    if (path === '/distributions') {
      assert.equal(role, 'DESTINATAIRE')
      return reply(requestId, 200, [{ id: ids.distribution, documentId: ids.document, filename: state.filename,
        distributedAt: date, active: !state.copiesRevoked, ...(state.copiesRevoked ? { revokedAt: date } : {}) }])
    }
    if (path === '/distributions/' + ids.distribution + '/copy') {
      assert.equal(role, 'DESTINATAIRE')
      if (state.revokedOnDownload || state.copiesRevoked) return problem(requestId, 410)
      return reply(requestId, 200, pdf, 'application/pdf')
    }
    if (path === '/distributions/' + ids.distribution + '/revoke') {
      assert.ok(role === 'EMETTEUR' || role === 'ADMIN')
      if (state.requireRecent && !state.recent) return problem(requestId, 401, 'reauthentication-required')
      state.copiesRevoked = true
      return reply(requestId, 204, null)
    }
    if (path === '/analyses' && method === 'POST') {
      assert.ok(role === 'ANALYSTE' || role === 'ADMIN')
      assert.equal(url.searchParams.get('documentId'), ids.document)
      await assertPdf()
      return reply(requestId, 201, { ...analysis, candidatesExamined: 12, truncated: true, techniquesFound: ['OPAC'],
        reasons: ['Résultat synthétique'], suspects: [{ distributionId: ids.distribution, documentId: ids.document,
          recipientId: ids.DESTINATAIRE, recipientEmail: emailFor('DESTINATAIRE'), fingerprintId: 'fixture-fingerprint',
          watermarkDetected: true, watermarkScore: 6.3, fingerprintDetected: true, fingerprintBits: 60,
          exactCopy: false, referenceIntegrity: true }] })
    }
    if (path === '/analyses') return reply(requestId, 200, [analysis])
    if (path === '/analyses/' + ids.analysis) return reply(requestId, 200, analysis)
    if (path === '/analyses/' + ids.analysis + '/report') return reply(requestId, 200, pdf, 'application/pdf')
    if (path === '/admin/users' && method === 'GET') return reply(requestId, 200, [user('ADMIN'), extraAccount])
    if (path === '/admin/users' && method === 'POST') {
      const data = JSON.parse(request.postData)
      assert.deepEqual(data, { email: 'other@example.test', password: testPassword, role: 'EMETTEUR' })
      return reply(requestId, 201, extraAccount)
    }
    if (path.startsWith('/admin/users/' + ids.account) && method === 'PATCH') {
      assert.equal(role, 'ADMIN')
      if (state.requireRecent && !state.recent) return problem(requestId, 401, 'reauthentication-required')
      const body = JSON.parse(request.postData)
      if (path.endsWith('/role')) extraAccount.role = body.role
      else extraAccount.enabled = body.enabled
      return reply(requestId, 200, extraAccount)
    }
    if (path === '/admin/audit') {
      assert.equal(role, 'ADMIN')
      const sequence = url.searchParams.get('offset') === '20' ? 1 : 21
      return reply(requestId, 200, { total: 21, entries: [{ sequence, type: 'DOCUMENT_UPLOAD',
        actor: ids.EMETTEUR, sourceIp: '192.0.2.1', requestId: 'fixture-request', timestamp: date,
        outcome: 'SUCCESS', detail: 'Import de test', hmac: hash }] })
    }
    if (path === '/admin/audit/verify') return reply(requestId, 200, { valid: true, headSequence: 21, headHmac: hash })
    assert.fail('Unexpected test API path: ' + method + ' ' + path)
  }
  return { state, stub, expire() { session = null }, getCookie: () => cookie }
}
