import { createServer } from 'node:http'
import { createHash } from 'node:crypto'
import { readFile, readdir } from 'node:fs/promises'

const dist = new URL('../dist/', import.meta.url)
const types = {
  html: 'text/html; charset=utf-8',
  js: 'text/javascript; charset=utf-8',
  css: 'text/css; charset=utf-8',
  svg: 'image/svg+xml',
  png: 'image/png',
  webmanifest: 'application/manifest+json; charset=utf-8',
}

export async function servePwaFixture() {
  const assets = await readdir(new URL('assets/', dist))
  const icons = await readdir(new URL('icons/', dist))
  const files = new Set(['/index.html', '/sw.js', '/manifest.webmanifest', '/secureproof.svg',
    ...assets.map((name) => '/assets/' + name), ...icons.map((name) => '/icons/' + name)])
  const shell = await readFile(new URL('index.html', dist))
  const worker = await readFile(new URL('sw.js', dist), 'utf8')
  const integrity = (contents) => 'sha384-' + createHash('sha384').update(contents).digest('base64')
  const shellIntegrity = integrity(shell)
  let release = 1
  let online = true

  const server = createServer(async (request, response) => {
    const path = new URL(request.url, 'http://127.0.0.1').pathname
    if (!online) {
      request.socket.destroy()
      return
    }
    if (request.method !== 'GET' || /^\/api(?:\/|$)/.test(path)) {
      response.writeHead(404).end()
      return
    }
    if (path === '/seed-test-caches') {
      response.writeHead(200, { 'Content-Type': types.html }).end('<!doctype html><title>Test local</title>')
      return
    }
    const file = files.has(path) ? path : '/index.html'
    try {
      const currentShell = release === 1 ? shell : Buffer.concat([shell, Buffer.from('\n<!-- Version de test ' + release + ' -->')])
      const contents = file === '/sw.js'
        ? worker.replace(shellIntegrity, integrity(currentShell))
        : file === '/index.html' ? currentShell : await readFile(new URL(file.slice(1), dist))
      const headers = { 'Content-Type': types[file.split('.').at(-1)], 'Cache-Control': 'no-store' }
      response.writeHead(200, headers)
      response.end(contents)
    } catch {
      response.writeHead(404).end()
    }
  })

  await new Promise((resolve, reject) => {
    server.once('error', reject)
    server.listen(0, '127.0.0.1', resolve)
  })
  return {
    origin: 'http://127.0.0.1:' + server.address().port,
    cachedPaths: [...files].filter((path) => path !== '/sw.js').sort(),
    publishUpdate() { release += 1 },
    setOnline(next) { online = next },
    close() { server.closeAllConnections(); return new Promise((resolve) => server.close(resolve)) },
  }
}
