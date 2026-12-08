# SecureProof — Frontend

Interface française de protection et de traçabilité des PDF. Le client intégré consomme les contrats REST du backend. L’atelier fournit les quatre espaces avec des données synthétiques indépendantes. [Cahier des charges](../docs/cahier_des_charges.pdf) · [Traçabilité](SECURITY_TRACEABILITY.md)

## Installation et lancement

Utiliser Node.js 22 et npm. Depuis la racine du dépôt sous Windows PowerShell, lancer les commandes suivantes. Sur Linux ou macOS, utiliser `npm`.

```powershell
npm.cmd --prefix frontend ci
npm.cmd --prefix frontend run dev -- --host localhost --port 5173 --strictPort
```

- [Application intégrée](http://localhost:5173/connexion). L’API locale doit répondre à `http://localhost:8080/api`. Vite relaie `/api` vers cette origine. Utiliser `localhost` côté navigateur pour respecter la liste d’origines CSRF du backend.
- [Atelier de développement](http://localhost:5173/atelier.html). Le sélecteur **Rôle de l’aperçu** ouvre chaque espace sans API ni identifiants réels. L’atelier est absent du build.

## Architecture et interfaces

React 18, TypeScript strict, React Router 7, Zustand, Axios, Vite 6, Tailwind CSS 4 et Vite PWA. `src/app/` gère les routes, les autorisations de navigation et le cycle de session. `src/services/` centralise le transport, la validation des réponses et les erreurs. Les écrans réutilisent les tableaux, formulaires et dialogues de `src/components/`. Le worker et l’atelier ont leurs propres entrées.

| Rôle | Interfaces reliées à l’API |
| --- | --- |
| Émetteur | Tableau de bord, documents personnels, import et protection automatique, téléchargement de la version protégée, vérification et historique, sélection des destinataires, distribution et révocation. |
| Destinataire | Tableau de bord, copies attribuées, état d’accès et téléchargement de la copie autorisée. |
| Analyste de sécurité | Tableau de bord, vérification et historique par document, historique des distributions, investigation et rapport PDF. |
| Administrateur | Tableau de bord, opérations documentaires autorisées, vérification, distribution, investigations, comptes, audit et contrôle de la chaîne. La liste documentaire reste personnelle. Un document autorisé peut être ouvert par UUID. |

Le parcours de connexion utilise des comptes provisionnés par un administrateur. Les autorisations réelles sont contrôlées par le serveur. La fiche de protection expose les empreintes des versions et les techniques renvoyées par l’API. L’identifiant incorporé reste confidentiel. [Inventaire des contrats](BACKEND_INTEGRATION.md#inventaire-des-contrats)

## API, session et confidentialité

- `VITE_API_BASE_URL` est un paramètre public de **build**. La valeur par défaut `/api` convient au routage de même origine. Les origines API HTTPS approuvées sont `https://api.secureproof.me/api` et `https://api.secureproof.local/api`. Le client refuse les origines externes non autorisées et les redirections.
- Le serveur émet un cookie PASETO HttpOnly, Secure et SameSite=Strict. Axios transmet les cookies avec `withCredentials`. L’application attend `GET /auth/me` avant de décider d’une redirection. Le jeton CSRF reste en mémoire et accompagne les mutations authentifiées. Le navigateur gère le renouvellement du cookie.
- Le client verrouille la vue après 15 minutes d’inactivité. Le serveur applique son propre plafond de huit heures et ses règles de renouvellement. Une déconnexion est confirmée par le serveur ou par la constatation d’une session déjà expirée. Une autre session annule les requêtes privées et remonte les vues. Le dialogue de connexion récente peut rejouer une seule opération confirmée après validation de la même identité.
- Le client demande `no-store` pour l’API. Les téléchargements vérifient le type et le préfixe PDF, puis libèrent l’URL temporaire. Le worker précache les seules ressources publiques avec intégrité SHA-384, exclut `/api` et attend la fin des opérations avant une mise à jour. Les vues privées sont démontées quand le navigateur perd sa connexion. [Traçabilité de sécurité](SECURITY_TRACEABILITY.md)

## Build et tests

```powershell
npm.cmd --prefix frontend run typecheck
npm.cmd --prefix frontend run build
npm.cmd --prefix frontend audit
npm.cmd --prefix frontend run preview -- --host localhost --port 4173 --strictPort
```

Le build écrit `frontend/dist/`. La [prévisualisation du build](http://localhost:4173/) sert ces fichiers. Une requête API de la prévisualisation nécessite un routage API de même origine ou une origine autorisée à la compilation. Les suites de test interceptent les requêtes de la prévisualisation locale.

```powershell
# Avec Vite sur localhost:5173
node frontend/tests/phase3.browser.mjs
node frontend/tests/phase3.browser.mjs --preview

# Avec Vite Preview sur localhost:4173
node frontend/tests/phase3.browser.mjs --production

# Après le build, via le frontal statique lancé par la suite
node frontend/tests/phase3.browser.mjs --pwa
```

Chrome utilise `CHROME_PATH` si défini. Le test d’atelier couvre 34 combinaisons page/rôle/état à 320, 390, 768 et 1 440 px. Les parcours intégrés contrôlent aussi cinq vues à ces quatre largeurs. Les essais Chrome utilisent un contrat de test, des cookies synthétiques et des PDF inoffensifs. [Suite navigateur](tests/phase3.browser.mjs)

## WildFly et limites

Les deux hôtes publics répondent sur le diagnostic de même origine `/api/health`. L’hôte API distinct n’a pas résolu dans le poste de validation. Le déploiement et les opérations avec comptes autorisés restent à vérifier. La vue de détail d’une copie s’appuie sur la liste du destinataire. L’historique des distributions nécessite un document source. L’API retourne des compteurs de téléchargement et fournit le détail des candidats à l’investigation à la soumission et dans le rapport PDF. [Transmission backend et WildFly](BACKEND_INTEGRATION.md)

## Attribution

ChatGPT (GPT-6) a relu les contrats, complété le raccordement frontend, révisé les scénarios navigateur et mis à jour cette documentation. Les contributions et estimations déjà déclarées par l’équipe sont conservées. [Plan d’implémentation](IMPLEMENTATION_PLAN.md#15-raccordement-au-backend-finalisé) · [Fiche d’attribution](../ATTRIBUTION.md)
