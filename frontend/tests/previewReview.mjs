import assert from 'node:assert/strict'
import { mkdir, writeFile } from 'node:fs/promises'
import { join } from 'node:path'

const firstDocument = 'c2eb728f-e79f-4d2f-a504-a527f3a40001'
const registeredDocument = 'c2eb728f-e79f-4d2f-a504-a527f3a40003'
const screens = {
  EMETTEUR: [
    ['/tableau-de-bord', 'Tableau de bord'],
    ['/documents', 'Mes documents'],
    ['/documents/importer', 'Importer un PDF'],
    ['/documents/' + firstDocument, 'Rapport d’audit interne.pdf'],
    ['/documents/' + registeredDocument, 'Dossier de conformité.pdf'],
    ['/documents/' + firstDocument + '/protection', 'Protection du document'],
    ['/verification', 'Vérification d’intégrité'],
    ['/distributions', 'Distributions'],
    ['/distributions/nouvelle', 'Nouvelle distribution'],
    ['/distributions/dist-026', 'Détails de la distribution', '13:17 UTC'],
    ['/distributions/dist-019', 'Détails de la distribution', 'Accès révoqué dans cet exemple'],
  ],
  DESTINATAIRE: [
    ['/tableau-de-bord', 'Tableau de bord'],
    ['/copies', 'Mes copies'],
    ['/copies/copie-026', 'Rapport d’audit interne.pdf', 'Accès disponible'],
    ['/copies/copie-019', 'Plan de continuité.pdf', 'Accès révoqué'],
  ],
  ANALYSTE: [
    ['/tableau-de-bord', 'Tableau de bord'],
    ['/investigations', 'Investigations'],
    ['/investigations/nouvelle', 'Nouvelle investigation'],
    ['/investigations/INV-2026-014', 'Détails de l’investigation'],
    ['/investigations/INV-2026-014/rapport', 'Rapport d’investigation'],
  ],
  ADMIN: [
    ['/tableau-de-bord', 'Tableau de bord'],
    ['/administration/utilisateurs', 'Gestion des utilisateurs'],
    ['/administration/utilisateurs/nouveau', 'Créer un utilisateur'],
    ['/administration/utilisateurs/compte-01', 'Modifier un utilisateur'],
    ['/administration/audit', 'Journal d’audit'],
    ['/administration/audit/evt-0141', 'Détails de l’événement'],
    ['/investigations', 'Investigations'],
    ['/investigations/INV-2026-014', 'Détails de l’investigation'],
    ['/investigations/INV-2026-014/rapport', 'Rapport d’investigation'],
  ],
  PUBLIC: [
    ['/connexion', 'Connexion'],
    ['/inscription', 'Créer un compte'],
    ['/session-expiree', 'Session expirée'],
    ['/acces-refuse', 'Accès refusé'],
    ['/hors-ligne', 'Hors connexion'],
    ['/introuvable', 'Page introuvable'],
  ],
}

const widths = [1440, 768, 390, 320]
const roleSelector = 'select[aria-label="Rôle de l’aperçu"]'
const mobileMenu = 'button[aria-label="Ouvrir la navigation"]'
const serialize = JSON.stringify

export async function reviewPreview({ origin, send, evaluate, until, text, field, click, button }) {
  const captureDirectory = process.env.SECUREPROOF_CAPTURE_DIR
  if (captureDirectory) await mkdir(captureDirectory, { recursive: true })
  await send('Page.navigate', { url: origin + '/atelier.html' })
  await text('Données synthétiques')

  const heading = (expected) => until(() => evaluate(
    'document.querySelector("main h1")?.textContent.trim()===' + serialize(expected),
  ), expected)

  async function route(path, expected, details) {
    await evaluate('location.hash=' + serialize('#' + path))
    await until(() => evaluate('location.hash===' + serialize('#' + path)), path)
    await heading(expected)
    if (details) await text(details)
    await evaluate('new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(()=>resolve(true))))')
  }

  async function role(value) {
    await field(roleSelector, value, 'change')
    await until(() => evaluate('document.querySelector(' + serialize(roleSelector) + ')?.value===' + serialize(value)), value)
    await text('Données synthétiques')
  }

  async function key(name, code, windowsVirtualKeyCode) {
    for (const type of ['keyDown', 'keyUp']) {
      const text = type === 'keyDown' && name === 'Enter' ? '\r' : undefined
      await send('Input.dispatchKeyEvent', { type, key: name, code, windowsVirtualKeyCode, text })
    }
  }

  for (const [audience, routes] of Object.entries(screens)) {
    if (audience !== 'PUBLIC') await role(audience)
    for (const [path, title, details] of routes) {
      await route(path, title, details)
      for (const width of widths) {
        await send('Emulation.setDeviceMetricsOverride', { width, height: 960, deviceScaleFactor: 1, mobile: false })
        const layout = await evaluate(`(() => {
          const visible = (element) => element.getClientRects().length > 0
          const controls = [...document.querySelectorAll('input, select, textarea, button')].filter(visible)
          const unlabeled = controls.filter((element) =>
            !(element.getAttribute('aria-label') || element.getAttribute('aria-labelledby') ||
              element.labels?.length || (element.matches('button') && element.textContent.trim())))
          return {
            overflow: document.documentElement.scrollWidth - document.documentElement.clientWidth,
            headings: document.querySelectorAll('main h1').length,
            unlabeled: unlabeled.map((element) => element.id || element.tagName),
          }
        })()`)
        assert.equal(layout.headings, 1, audience + ' ' + path)
        assert.ok(layout.overflow <= 1, 'Débordement horizontal ' + audience + ' ' + path + ' ' + width + ' px (' + layout.overflow + ' px)')
        assert.deepEqual(layout.unlabeled, [], 'Contrôles sans libellé ' + audience + ' ' + path)
        if (captureDirectory && (width === 1440 || width === 390)) {
          const slug = path.replace(/^\//, '').replaceAll('/', '-')
          const { data } = await send('Page.captureScreenshot', { format: 'png', fromSurface: true })
          await writeFile(join(captureDirectory, audience + '-' + width + '-' + slug + '.png'), Buffer.from(data, 'base64'))
        }
      }
    }
  }

  await route('/connexion', 'Connexion')
  await until(() => evaluate('document.activeElement?.id==="contenu"'), 'focus de la page publique')
  await key('Tab', 'Tab', 9)
  assert.ok(await evaluate('document.activeElement?.id==="email"'), 'Le premier champ reçoit le focus clavier')
  await route('/tableau-de-bord', 'Tableau de bord')
  await role('EMETTEUR')
  await route('/documents', 'Mes documents')
  await field('input[type="search"]', 'introuvable')
  await text('Aucun résultat')
  await button('Réinitialiser les filtres')
  await text('Rapport d’audit interne.pdf')
  await click('button[aria-label="Page suivante"]')
  await text('Plan de continuité.pdf')

  await evaluate('document.querySelector(' + serialize(mobileMenu) + ').focus()')
  assert.ok(await evaluate('document.activeElement.matches(' + serialize(mobileMenu) + ')'))
  await key('Enter', 'Enter', 13)
  await until(() => evaluate('!!document.querySelector("dialog[open]")'), 'menu mobile')
  assert.ok(await evaluate('document.querySelector("dialog[open]").contains(document.activeElement)'))
  await key('Escape', 'Escape', 27)
  await until(() => evaluate('!document.querySelector("dialog[open]")'), 'menu fermé')
  assert.ok(await evaluate('document.activeElement.matches(' + serialize(mobileMenu) + ')'))
  await key('Enter', 'Enter', 13)
  await until(() => evaluate('!!document.querySelector("dialog[open]")'), 'menu mobile rouvert')
  await click('dialog[open] a[href="#/verification"]')
  await heading('Vérification d’intégrité')
  await text('Historique des vérifications')
  await until(() => evaluate('document.activeElement?.id==="contenu" && !document.querySelector("dialog[open]")'), 'focus après navigation')

  await route('/documents/importer', 'Importer un PDF')
  await evaluate('document.querySelector("input[type=file]").focus()')
  assert.ok(await evaluate('document.activeElement.labels[0].textContent.includes("Choisir un fichier PDF")'))
  await evaluate('(()=>{const files=new DataTransfer();files.items.add(new File(["%PDF-1.7"],"sélection.pdf"));' +
    'document.querySelector(".dropzone").dispatchEvent(new DragEvent("drop",{dataTransfer:files,bubbles:true}));})()')
  await text('Contrôle local réussi')
  await button('Contrôler localement')
  await text('Aucun fichier n’a été envoyé.')

  await route('/distributions/nouvelle', 'Nouvelle distribution')
  await field('#distribution-document', firstDocument, 'change')
  await button('Vérifier la sélection')
  await text('Sélectionnez au moins un destinataire.')
  assert.ok(await evaluate('document.activeElement.type==="search"'))
  await click('input[type=checkbox]')
  await button('Vérifier la sélection')
  await text('Aucune copie ne sera créée')
  await key('Escape', 'Escape', 27)
  await route('/distributions/dist-026', 'Détails de la distribution')
  await button('Révoquer l’accès')
  await text('Les copies déjà téléchargées restent chez leurs destinataires.')
  assert.ok(await evaluate('document.querySelector("dialog[open] .button-danger").disabled'))
  await key('Escape', 'Escape', 27)

  await role('DESTINATAIRE')
  await route('/copies/copie-019', 'Plan de continuité.pdf')
  assert.ok(await evaluate('Array.from(document.querySelectorAll("button")).some(b=>b.disabled&&b.textContent.trim()==="Télécharger le PDF")'))
  await role('ANALYSTE')
  await route('/investigations/INV-2026-014/rapport', 'Rapport d’investigation')
  await text('Intégrité du PDF')
  await text('Confiance d’attribution')
  await text('Aucune analyse PDF n’a été exécutée.')
  assert.ok(await evaluate('!document.querySelector("iframe,embed,object")'))

  await role('ADMIN')
  await route('/administration/utilisateurs/compte-01', 'Modifier un utilisateur')
  await button('Désactiver le compte')
  assert.ok(await evaluate('document.querySelector("dialog[open] .button-danger").disabled'))
  await key('Escape', 'Escape', 27)
  await route('/administration/audit', 'Journal d’audit')
  await field('#audit-from', '2026-12-07', 'change')
  await field('#audit-to', '2026-12-04', 'change')
  await text('La date de fin précède la date de début.')
  await button('Réinitialiser')
  await route('/administration/audit/evt-0141', 'Détails de l’événement')
  await text('requete-exemple-0141')
  console.log('Aperçu : ' + Object.values(screens).flat().length + ' écrans sur quatre largeurs, boutons, formulaires et clavier vérifiés.')
}
