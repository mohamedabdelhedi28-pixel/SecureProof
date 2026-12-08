# SecureProof — Contrats REST et transmission WildFly

Référence locale `d16b339` du 8 décembre 2026. Les ressources et filtres Java font foi. Les contrôles de la branche frontend utilisent des réponses interceptées et préservent l’autorisation serveur. [API REST du dépôt](../README.md#api-rest) · [Matrice backend](../docs/matrice_exigences_tests.md)

## Inventaire des contrats

Chemins relatifs à la base `/api`. Une mutation authentifiée comporte le cookie et `X-CSRF-Token`. Les dates du contrat sont des instants UTC.

| Domaine | Méthode et chemin | Entrée et résultat | Autorisation / cas particuliers |
| --- | --- | --- | --- |
| Diagnostic | `GET /health` | `200` JSON avec service, statut et timestamp | Public. Utilisé pour la recette publique en lecture seule. |
| Session | `POST /auth/login` | JSON `{email,password}` → `200 {user,csrfToken}` et cookie | Public, contrôle d’Origin. Erreurs `400`, `401`, `429`. |
| Session | `GET /auth/me` | `200 {user,csrfToken}` dont `user {id,email,role,enabled,createdAt}` | Tous les rôles, `401` hors session. |
| Session | `POST /auth/logout` | Corps JSON vide → `204` et suppression du cookie | Tous les rôles. Révocation du jeton côté serveur et confirmation côté client. |
| Indicateurs | `GET /dashboard` | `200 {role,indicators}`, compteurs entiers par rôle | Tous les rôles. Aucun compteur de démonstration en production. |
| Documents | `GET /documents`, `GET /documents/{id}` | `200` tableau personnel ou fiche `{id,filename,sha256,sizeBytes,uploadedAt,protected,protectedSha256?,techniques?}` | Émetteur, admin. Détail et fichier soumis au contrôle de propriété ou privilège admin. |
| Documents | `POST /documents?filename=` | PDF binaire `application/pdf` → `201` fiche protégée | Émetteur, admin. Protection automatique. Rien à décoder dans le navigateur. |
| Documents | `GET /documents/{id}/protected` | `200 application/pdf` | Propriétaire émetteur ou admin. `409` si version absente ou fichier refusé par le serveur. |
| Documents | `DELETE /documents/{id}` | `204` | Admin. Confirmation explicite. Suppression des fichiers et révocation des distributions. |
| Vérification | `POST /verifications` | PDF binaire → `200` avec verdict, hash soumis, date, techniques, état de la référence et objet document/copie si autorisés | Émetteur, analyste, admin. Quatre verdicts `INTACT`, `MODIFIED`, `UNKNOWN_ID`, `NOT_EXTRACTABLE`. |
| Vérification | `GET /documents/{id}/verifications` | `200` tableau avec verdict, hash, acteur, date et association de copie éventuelle | Propriétaire émetteur, admin ou analyste. |
| Distribution | `GET /recipients` | `200` liste `{id,email}` des comptes destinataires actifs | Émetteur, admin. |
| Distribution | `POST /documents/{id}/distributions` | `{recipientIds}` de 1 à 10 IDs distincts → `201` tableau d’enregistrements individuels | Propriétaire émetteur ou admin. Le serveur rejette les doublons, l’absence de protection et les références invalides. |
| Distribution | `GET /documents/{id}/distributions` | `200` tableau avec destinataire, SHA-256 de la copie, date, état, nombre de téléchargements et intégrité de la référence | Propriétaire émetteur, admin ou analyste. `fingerprintId` réservé à l’admin et l’analyste. |
| Distribution | `POST /distributions/{id}/revoke` | `204` | Propriétaire émetteur ou admin selon le contrôle serveur. Connexion récente de 10 minutes exigée. Un nouvel appel après révocation peut retourner `409`. |
| Copies | `GET /distributions` | `200` liste des copies attribuées avec nom, document, date et état | Destinataire. Aucun hash ni fingerprint dans cette réponse. |
| Copies | `GET /distributions/{id}/copy` | `200 application/pdf` | Destinataire désigné. `404` si hors périmètre, `410` si révoquée, `409` si la copie échoue au contrôle serveur. |
| Investigation | `POST /analyses?documentId=` | PDF binaire et référence UUID facultative → `201` résultat et candidats | Analyste, admin. Intégrité et confiance distinctes, nombre de candidats, troncature, techniques et éléments d’attribution. |
| Investigation | `GET /analyses`, `GET /analyses/{id}`, `GET /analyses/{id}/report` | `200` historique récent, résumé ou PDF | Analyste, admin. Le PDF contient le détail durable des observations. `409` si son intégrité échoue. |
| Comptes | `GET /admin/users`, `POST /admin/users` | Liste `200` ou création `201` avec `{email,password,role}` | Admin. Mot de passe de 12 à 128 caractères et refus des doublons. |
| Comptes | `PATCH /admin/users/{id}/role`, `PATCH /admin/users/{id}/status` | `{role}` ou `{enabled}` → compte mis à jour `200` | Admin, connexion récente. Auto-modification interdite, dernier compte admin actif protégé. |
| Audit | `GET /admin/audit` | `200 {total,entries}`. Filtres `type`, `actor`, `outcome`, `from`, `to`, `q`, `limit`, `offset` | Admin. Le détail provient de l’entrée autorisée de la page. Les dates calendaires incluent le jour de fin UTC. |
| Audit | `GET /admin/audit/verify` | `200 {valid,headSequence,headHmac}` | Admin. Le serveur journalise cette vérification. |

Les uploads acceptent 20 Mio au maximum. Le client traite les refus `400`, `401`, `403`, `404`, `409`, `410`, `413`, `415`, `422`, `429` et `503` sans afficher les détails bruts. Il distingue le type `https://secureproof.me/errors/reauthentication-required` d’un 401 ordinaire. Quand `Retry-After` est disponible, le bouton de nouvel essai attend l’échéance. Un transfert interrompu doit être rapproché de l’historique avant une nouvelle soumission.

## Écarts de contrat et recette restante

- **Sessions.** Le client verrouille la vue après 15 minutes d’inactivité. Le serveur émet des cookies de 30 minutes et peut les renouveler après 10 minutes, avec plafond absolu de 8 h. Un rechargement peut restaurer un cookie encore accepté. Valider l’expiration serveur, la révocation sur plusieurs onglets et les renouvellements concurrents sur WildFly. Le contrat courant ne comporte pas de défi TOTP.
- **Références.** L’UUID stéganographique reste serveur. Le serveur n’expose ni téléchargement de l’original ni historique global des distributions. Les détails de copie et de compte utilisent leurs listes autorisées. Aucun horodatage de dernier téléchargement n’est disponible dans les DTO de distribution.
- **Audit et analyses.** Le journal n’a pas de lecture REST par séquence. Le détail utilise les valeurs de la page courante. La liste et le détail d’analyse contiennent les résumés. Les candidats sont restitués à la soumission et dans le PDF.
- **Recette avec comptes dédiés.** Tester en environnement isolé les quatre rôles, session et CSRF, droits d’objet, import et téléchargement, vérification réelle des quatre verdicts, révocation, rapport, rôles, audit et contrôles de persistance. Les tests locaux n’exécutent aucune mutation publique.

## Hébergement WildFly

- Les hôtes `secureproof.me` et `www.secureproof.me` ont répondu `200 application/json` sur `/api/health`. Une lecture anonyme de `/api/auth/me` sur l’hôte principal a répondu `401 application/problem+json`. `api.secureproof.me` n’a pas été résolu par le poste et `localhost:8080` refusait la connexion. Le chemin de même origine est atteint avec la valeur de build `/api`. Vérifier la base réellement injectée par le déploiement, qui positionne une origine API séparée. [Script de déploiement](../deploy/deploy.sh) · [Hôte API](../deploy/api-prod.properties)
- Sur l’hôte principal, une route documentaire imbriquée a renvoyé le shell SPA avec le statut `404 text/html`. Le manifeste répond `200 application/octet-stream` et le worker `200 application/javascript`. La racine renvoie HSTS et nosniff. La réponse HTTP observée ne contient ni CSP ni en-tête anti-framing. Corriger le statut du fallback SPA, servir le manifeste en `application/manifest+json` et appliquer la politique HTTP attendue. [Configuration de l’hôte statique](../deploy/default-host.cli)
- Pour le chemin inter-origines, confirmer DNS, TLS, prérequêtes et CORS avec credentials depuis chacun des deux hôtes. Vérifier `X-CSRF-Token` et l’exposition de `Retry-After` aux réponses inter-origines. La liste CLI consultée ne mentionne pas cet en-tête exposé. Valider la politique d’Origin du filtre CSRF et le cookie host-only. [CLI API](../deploy/add-api.cli) · [CLI hôte statique](../deploy/default-host.cli)
- Contrôler la racine de `dist/`, les MIME de `/sw.js`, du manifeste et des icônes, les accès directs aux routes imbriquées et le statut du fallback SPA, les en-têtes CSP HTTP avec anti-framing, le no-store des réponses privées et les limites de transfert. [Matrice SEC](SECURITY_TRACEABILITY.md)

Le README racine conserve des descriptions de raccordement antérieures. La section frontend, les commandes de lancement sous `localhost` et le bilan des routes sont à actualiser avec l’équipe. Une ligne de contribution distincte peut être ajoutée à la fiche d’attribution avec une estimation fournie par l’équipe. Les entrées actuelles sont intactes. La note de fin de la matrice backend sur les écrans encore à raccorder décrit l’état avant cette branche.
