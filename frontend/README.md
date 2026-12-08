# SecureProof — Frontend

Interface française de protection et de traçabilité de PDF. Le client intégré utilise les contrats REST présents dans le dépôt. L’atelier de développement permet d’examiner les quatre espaces cibles avec des données synthétiques. [Cahier des charges](../docs/cahier_des_charges.pdf) · [Matrice SEC et EF](SECURITY_TRACEABILITY.md)

## Démarrer

Utiliser Node.js 22 et npm. Exécuter les commandes depuis la racine du dépôt. Les exemples utilisent `npm.cmd` sous Windows PowerShell. Sur les autres systèmes, utiliser `npm`.

```powershell
npm.cmd --prefix frontend ci
npm.cmd --prefix frontend run dev -- --host 127.0.0.1 --port 5173 --strictPort
```

- [Application intégrée](http://127.0.0.1:5173/connexion). Vite transmet `/api` à `http://localhost:8080`. La connexion et les opérations documentaires nécessitent l’API réelle.
- [Atelier de développement](http://127.0.0.1:5173/atelier.html). Choisir **Rôle de l’aperçu** dans l’en-tête. L’atelier ne requiert aucun serveur API. Les contrôles et résultats qu’il affiche sont des exemples identifiés à l’écran.

## Architecture et interfaces

React 18, TypeScript strict, React Router 7, Zustand, Axios, Vite 6, Tailwind CSS 4, Lucide et Vite PWA. `src/app/` regroupe les routes, la politique et les layouts. `src/features/` regroupe les écrans métier et leurs états. `src/services/` isole les contrats Axios, leur validation et les erreurs. `src/store/` contient la session en mémoire. `src/pwa/` contient le worker, l’état de connectivité et les mises à jour. `src/preview/` est chargé depuis la page d’atelier en développement. [Plan et inventaire des routes](IMPLEMENTATION_PLAN.md)

| Espace | Interfaces |
| --- | --- |
| Public | Connexion, inscription de démonstration, session expirée, refus, erreur de route et état hors connexion. |
| Émetteur | Tableau de bord, liste, import, fiche et références du PDF, protection et vérification, historique et gestion des distributions. Le rôle REST `SUBMITTER` utilise la liste, l’import, le détail autorisé et l’écran de vérification indisponible. |
| Destinataire | Tableau de bord et copies attribuées, détail et état d’accès. Le téléchargement réel attend le contrat serveur. |
| Analyste | Historique, soumission de PDF, rapport, preuves, verdict d’intégrité et niveau d’attribution. L’analyse réelle attend le moteur et le contrat. |
| Administrateur | Comptes et rôles, audit filtré, consultation d’analyses. Le rôle REST `ADMIN` dispose aussi de sa liste et de son import personnels et des fiches autorisées. La suppression reste désactivée. |
| Vérificateur actuel | Tableau de bord et accès direct à une fiche autorisée par le serveur. Aucune liste ou capacité d’analyse n’est publiée pour ce rôle. |

## API et sécurité

`VITE_API_BASE_URL` est un réglage public du build. Utiliser `/api` pour un frontal de même origine, ou la base HTTPS déclarée du host API `https://api.secureproof.local/api` ou `https://api.secureproof.tn/api`. Une origine distincte non autorisée est refusée. Une adresse de boucle locale distincte est acceptée uniquement en développement. Le transfert utilise par défaut un indicateur indéterminé. Activer `VITE_API_STREAM_UPLOAD=true` seulement après validation du chemin d’envoi Fetch HTTP/2+. [Validation de l’origine](src/services/apiBase.ts) · [Transport](src/services/apiClient.ts)

Le jeton Bearer PASETO est conservé en mémoire. Les claims servent à l’interface et à l’expiration locale. L’API reste responsable de la signature, du rôle et de l’objet. La session locale expire après 15 minutes d’inactivité ou au premier plafond atteint entre `exp` et huit heures depuis l’émission. La déconnexion annule les appels et vide les vues privées. Le navigateur contrôle la taille et les cinq octets de signature du PDF. Les contrôles de structure et de contenu relèvent du moteur serveur. [Session](src/store/authStore.ts) · [Matrice SEC](SECURITY_TRACEABILITY.md)

Le worker de production précache seulement l’interface publique et les assets approuvés, avec intégrité SHA-384. L’API, les origines externes et les téléchargements confidentiels restent hors cache. L’application suspend les soumissions pendant une coupure et propose sa mise à jour après les opérations en cours. La CSP compilée restreint les ressources et connexions. Le frontal doit encore fournir les protections HTTP, dont l’anti-framing. [Worker](src/pwa/sw.ts) · [Configuration du build](vite.config.ts)

## Build et tests

```powershell
npm.cmd --prefix frontend run typecheck
npm.cmd --prefix frontend run build
npm.cmd --prefix frontend audit
npm.cmd --prefix frontend run preview -- --host 127.0.0.1 --port 4173 --strictPort
```

Le build écrit `frontend/dist/`. La [prévisualisation du build](http://127.0.0.1:4173/) utilise ce dossier. L’atelier et ses fixtures sont propres au serveur de développement.

Les tests Chrome utilisent `CHROME_PATH` lorsqu’il est défini, sinon le chemin d’installation Chrome standard sur Windows. Les réponses API des tests sont interceptées dans le navigateur.

```powershell
# Avec le serveur de développement sur 5173
node frontend/tests/phase3.browser.mjs
node frontend/tests/phase3.browser.mjs --preview

# Avec le serveur de prévisualisation Vite sur 4173
node frontend/tests/phase3.browser.mjs --production

# Après le build, avec un frontal de test statique lancé par la suite
node frontend/tests/phase3.browser.mjs --pwa
```

Pour capturer la revue visuelle, définir `SECUREPROOF_CAPTURE_DIR` sur un dossier temporaire avant le test `--preview`. [Tests navigateur](tests/phase3.browser.mjs) · [Revue de l’atelier](tests/previewReview.mjs)

## WildFly et limites

Publier le contenu de `frontend/dist/` à la racine du host frontend. Les fichiers `/sw.js`, `/manifest.webmanifest`, `/icons/` et `/assets/` doivent être servis directement avec leurs types MIME. L’accès direct à une route de la SPA doit fournir `index.html`. Les réponses et erreurs API restent hors du repli SPA. Sur des hôtes distincts, le build exige l’origine API effective et le serveur doit accepter les prérequêtes CORS du frontend HTTPS. [Handoff backend et exploitation](BACKEND_INTEGRATION.md)

La validation locale couvre le client et le build. La démonstration intégrée attend un WildFly isolé et des identités de test. L’autorisation de `/verify` et de la suppression admin, les sessions cookie/CSRF, la persistance, la protection PDF, les copies, l’investigation, les comptes et l’audit attendent les contrôles ou contrats recensés dans le handoff. [Validation finale](IMPLEMENTATION_PLAN.md#14-validation-finale--phase-5)

## Attribution

ChatGPT (GPT-6) a contribué à la planification et a généré ou révisé le code, les tests et la documentation frontend détaillés dans le plan. Les vérifications attribuées aux phases sont celles exécutées durant cette session. Les spécifications, la validation d’équipe et les contributions préexistantes gardent leurs auteurs respectifs. [Plan et attribution des phases](IMPLEMENTATION_PLAN.md) · [Fiche du projet](../ATTRIBUTION.md)
