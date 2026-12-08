import { defineConfig } from 'vite'
import { createHash } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { VitePWA } from 'vite-plugin-pwa'
import { trustedApiOrigins } from './src/services/apiBase'

let outputDirectory = fileURLToPath(new URL('./dist', import.meta.url))

export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
    {
      name: 'secureproof-csp',
      apply: 'build',
      configResolved: (config) => { outputDirectory = resolve(config.root, config.build.outDir) },
      transformIndexHtml: {
        order: 'pre',
        handler: () => [{
          tag: 'meta',
          attrs: {
            'http-equiv': 'Content-Security-Policy',
            content: [
              "default-src 'none'", "base-uri 'none'", "object-src 'none'", "form-action 'none'",
              "script-src 'self'", "style-src 'self'", "img-src 'self'", "font-src 'self'",
              "worker-src 'self'", "manifest-src 'self'", "connect-src 'self' " + trustedApiOrigins.join(' '),
            ].join('; '),
          },
          injectTo: 'head-prepend',
        }],
      },
    },
    VitePWA({
      strategies: 'injectManifest',
      srcDir: 'src/pwa',
      filename: 'sw.ts',
      registerType: 'prompt',
      injectRegister: false,
      includeManifestIcons: false,
      manifest: {
        name: 'SecureProof',
        short_name: 'SecureProof',
        description: 'Protection et traçabilité des documents PDF',
        lang: 'fr',
        dir: 'ltr',
        id: '/',
        start_url: '/',
        scope: '/',
        theme_color: '#0f766e',
        background_color: '#f5f7f8',
        display: 'standalone',
        icons: [
          { src: '/icons/icon-192.png', sizes: '192x192', type: 'image/png', purpose: 'any' },
          { src: '/icons/icon-512.png', sizes: '512x512', type: 'image/png', purpose: 'any' },
          { src: '/icons/icon-maskable-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
        ],
      },
      injectManifest: {
        globPatterns: ['index.html', 'manifest.webmanifest', 'secureproof.svg', 'icons/icon-{192,512,maskable-512}.png', 'assets/*.{js,css}'],
        manifestTransforms: [async (entries) => ({
          manifest: await Promise.all(entries.map(async (entry) => {
            const contents = await readFile(resolve(outputDirectory, entry.url))
            return { ...entry, integrity: 'sha384-' + createHash('sha384').update(contents).digest('base64') }
          })),
          warnings: [],
        })],
      }
    })
  ],
  build: {
    rollupOptions: { input: fileURLToPath(new URL('./index.html', import.meta.url)) }
  },
  server: {
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  }
})
