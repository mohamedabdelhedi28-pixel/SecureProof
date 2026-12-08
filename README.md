# SecureProof

Plateforme de protection et de traçabilité de documents PDF par stéganographie, watermarking et fingerprinting.

## Équipe (Trinôme n°2)

| Membre | Email | Rôle |
|---|---|---|
| FOURATI Mahmoud | mahmoud.fourati@supcom.tn | Dev Frontend PWA / Expert SRE |
| ABDELHEDI Mohamed | abdelhedi.mohamed@supcom.tn | Lead Dev Backend / Expert Crypto |
| IBEN ROMDHANE Rayen | rayen.ibenromdhane@supcom.tn | Frontend PWA, CI/CD SecDevOps, déploiement WildFly |

---

## Architecture

```
secureproof/
├── backend/                       (Maven multi-modules)
│   ├── db/                        Scripts SQL MySQL : schema.sql (001), 002_document_protection.sql, 003_distributions.sql, 004_analyses.sql, mysql-security.sql (droits + triggers)
│   ├── secureproof-common/        JAR — configuration, chargement des secrets, erreurs RFC 9457, rate limiting
│   ├── secureproof-pdf-engine/    JAR — contrat avec le worker PDF (protocole, magic bytes, taille) — sans dépendance
│   ├── secureproof-pdf-worker/    JAR autonome — PDFBox : validation, stéganographie PDFSteg + OPAC, watermark DCT + fingerprint QIM (processus isolé)
│   ├── secureproof-iam/           JAR — authentification PASETO v4.public + hachage Argon2id
│   ├── secureproof-audit/         JAR — journal d'audit append-only avec chaînage HMAC-SHA256
│   └── secureproof-api/           WAR — ressources JAX-RS, lancement du worker, HMAC d'intégrité, persistence.xml
└── frontend/                      React 18 + TypeScript + Vite (PWA/SPA)
```

**Stack :** Java 25 · Jakarta EE 11 · WildFly 42 · JPA (Hibernate 7.4) · MySQL 8.4 LTS · React 18 + Vite

### Frontend (PWA)

L'application intégrée utilise l'API REST pour l'inscription, la connexion, l'import de PDF et la consultation des documents avec leur empreinte SHA-256 d'origine. La PWA propose un écran hors ligne et conserve en cache les ressources statiques de l'interface.

L'atelier de développement présente les quatre rôles cibles avec des données synthétiques.

| Rôle | Interfaces |
|---|---|
| Émetteur | Tableau de bord, documents, protection, vérification et distributions |
| Destinataire | Copies attribuées, détail et statut d'accès |
| Analyste de sécurité | Investigations, rapports et confiance d'attribution |
| Administrateur | Gestion des utilisateurs et des rôles, journal d'audit |

---

## Choix de sécurité

### Authentification (secureproof-iam)
- **Session par cookie** `__Host-sp_session` (HttpOnly, Secure, SameSite=Strict) contenant un jeton **PASETO v4.public** — le jeton n'est jamais accessible au JavaScript (S-02). Durée 30 min, renouvelée pendant l'activité, limite absolue 8 h.
- **Anti-CSRF** (T-05) : jeton synchroniseur lié à la session (`X-CSRF-Token`) + contrôle de l'en-tête `Origin` sur toutes les requêtes modifiant l'état.
- **Verrouillage** (S-01) : 5 échecs en 15 min verrouillent l'identifiant 15 min ; alerte d'audit après 10 échecs en 5 min.
- **Déconnexion réelle** : le jeton est révoqué côté serveur ; un compte désactivé perd immédiatement ses sessions ; un changement de rôle s'applique à la requête suivante.
- **Clés hors du code** (I-03) : graine Ed25519 et clé HMAC d'audit lues depuis la configuration (voir plus bas).
- **PASETO v4.public** (Ed25519, natif Java 25) — pas de JWT, pas d'algorithme `none`, pas de confusion RS/HS.
- **Pre-Authentication Encoding (PAE)** : lie l'en-tête `v4.public.` au payload avant signature — un jeton ne peut pas être réinterprété sous un autre type de PASETO.
- **Argon2id** (m=12 288 Ko, t=3, p=1 — seuil OWASP minimum) pour le hachage des mots de passe côté serveur.
- Comparaison de hash en temps constant via `MessageDigest.isEqual()`.
- Réponse identique pour « email inconnu » et « mot de passe erroné » — prévention de l'énumération de comptes.

### Contrôle d'accès
- **Refus par défaut** (E-01) : `AuthorizationFeature` applique `@RolesAllowed` / `@PermitAll` / `@DenyAll` sur chaque méthode et refuse toute méthode non annotée. (Sur WildFly, RESTEasy n'applique pas ces annotations aux ressources CDI sans configuration.) Le test d'architecture vérifie en plus que chaque endpoint est annoté et n'utilise que des rôles existants.
- **`OwnershipGuard.requireOwnerOrAdmin()`** (I-01) : contrôle d'appartenance de chaque objet ; une ressource d'un autre utilisateur répond **404**, comme une ressource inexistante.
- Rôles du cahier des charges : `ADMIN`, `EMETTEUR`, `DESTINATAIRE`, `ANALYSTE`. Pas d'inscription publique : l'administrateur crée les comptes.
- Opérations sensibles (changement de rôle, désactivation) : connexion de moins de 10 min exigée.
- **Limitation de débit** (D-02) : 100 requêtes/min/IP, 5 imports/min et 10 vérifications/min par utilisateur → `429` + `Retry-After`.

### Journal d'audit (secureproof-audit)
- **Append-only, à trois niveaux** : l'application n'a aucune méthode de modification ; le compte MySQL n'a que `SELECT, INSERT` sur `audit_log` ; des triggers refusent `UPDATE`/`DELETE` même à un compte privilégié.
- **Chaînage HMAC-SHA256** : chaque entrée couvre ses propres champs + le HMAC de l'entrée précédente → insertion, modification ou suppression rompent la chaîne, détectée par `verifyChain()`.
- **LogSanitizer** : neutralise les injections CRLF (`\r\n` → `[CRLF]`) et masque les valeurs sensibles (mots de passe, tokens, secrets) avant écriture dans le journal.
- Chaque entrée contient compte, action, résultat, horodatage UTC, **IP et identifiant de requête** ; champs encodés avec leur longueur avant HMAC.
- Clé HMAC lue depuis la configuration ; vérification quotidienne de la chaîne et ancrage de la tête dans un fichier indépendant (`AuditIntegrityJob`).
- La chaîne continue après un redémarrage (tête relue en base). Les valeurs sont normalisées **avant** signature (longueur des colonnes, UTF-8 valide, horodatage à la microseconde) : ce qui est relu est exactement ce qui a été signé.
- Une entrée d'audit est validée dans sa propre transaction (`REQUIRES_NEW`) : un refus garde sa trace même si l'opération est annulée. Si l'audit ne peut pas être écrit, la requête échoue (fail closed).

### Persistance (MySQL, JPA)
- **Le schéma appartient au DBA, pas à l'application** : `backend/db/schema.sql` crée les tables ; Hibernate ne fait que **valider** (`hbm2ddl=validate`) et refuse de démarrer si le schéma ne correspond pas aux entités.
- **Moindre privilège** (E-02, T-03) : le compte `secureproof_app` n'a que les droits DML nécessaires, table par table (pas de `DELETE` sur `users`, pas de DDL, pas de `GRANT`). Voir `backend/db/mysql-security.sql`.
- **Aucun identifiant dans l'application** : la datasource `java:jboss/datasources/SecureProofDS` est définie dans WildFly avec des expressions `${env.…}` ; `standalone.xml` ne contient jamais le mot de passe. Connexion **TLS** (`sslMode=REQUIRED` en dev, `VERIFY_IDENTITY` en prod).
- **Injection SQL** (T-04) : uniquement des requêtes JPQL à paramètres liés, aucune concaténation.
- Contraintes en base en plus des contrôles applicatifs : email unique, rôle dans une liste fermée (`CHECK`), clé étrangère document → propriétaire.
- **Données sensibles au repos** : mots de passe en Argon2id ; les verrous de connexion sont indexés par le SHA-256 de l'identifiant (les emails tentés ne sont pas stockés en clair) ; les fichiers PDF restent sur disque, hors base.
- Persistés et donc conservés au redémarrage : comptes, documents, journal d'audit, **sessions révoquées** (une déconnexion reste effective) et **verrous de connexion** (un redémarrage ne débloque pas un compte attaqué).
- Verrou pessimiste sur les administrateurs lors d'un changement de rôle/statut : deux administrateurs ne peuvent pas se rétrograder mutuellement en même temps et laisser l'application sans admin. Verrouillage optimiste (`version`) sur les comptes.

### Gestion des erreurs
- `GlobalExceptionMapper` : unique point d'entrée pour toutes les exceptions JAX-RS.
- Format **RFC 9457 Problem Details** (`application/problem+json`) avec `type`, `title`, `status`, `detail`, `instance`.
- Aucune stack trace, requête SQL, chemin interne ou indice d'énumération n'est renvoyé au client.

### Traitement des PDF (moteur isolé, SEC-DOC-01..09)
- Avant tout traitement : lecture bornée, magic bytes `%PDF-`, 20 Mio maximum.
- **Processus séparé** (SEC-DOC-09) : chaque import ou vérification lance une JVM neuve (`secureproof-pdf-worker.jar`, embarqué dans le WAR). PDFBox n'est jamais chargé dans WildFly : un PDF piégé qui ferait planter ou exploiterait le parseur n'atteint ni la mémoire, ni les clés, ni la base de l'application.
  - Limites : tas de 512 Mio (≈ 720 Mio au total), délai de 30 s puis arrêt forcé, sortie sur `OutOfMemoryError`.
  - **Environnement vidé** : aucun secret hérité. Répertoire de travail privé, supprimé ensuite ; connexions réseau envoyées vers un proxy fermé.
  - En production Linux, `secureproof.engine.command-prefix` permet d'ajouter un bac à sable OS (`systemd-run … -p MemoryMax=768M -p IPAddressDeny=any` ou `unshare --net`).
- **Concurrence bornée** (SEC-RES-02) : 2 traitements simultanés et 20 en attente ; au-delà, `503` avec `Retry-After`.
- **Validation structurelle** (SEC-DOC-02/03) : PDF chiffré, malformé, de plus de 200 pages ou trop complexe refusé. Le refus est aussi déclenché par la présence de JavaScript (même imbriqué dans une annotation), de fichiers embarqués, d'actions Launch, SubmitForm, ImportData, RichMedia… ou d'un formulaire XFA. Résultat : `422` `pdf-rejected` avec la raison. Les PDF soumis en vérification subissent les mêmes contrôles (SEC-DOC-05).
- La sortie du worker est traitée comme **non fiable** : clés et valeurs attendues uniquement, cohérence avec le code de sortie, taille plafonnée. En cas de doute, c'est un échec, jamais un succès.
- Stockage privé sous un nom UUID aléatoire, hors racine web (I-02). Le nom fourni par l'utilisateur n'est qu'une métadonnée nettoyée.

### Protection et vérification d'intégrité (EF-05..10, SEC-INT-01..04)
- **Import** : SHA-256 de l'original → UUID v4 (`SecureRandom`) caché par **PDFSteg** et **OPAC** → SHA-256 de la version protégée → **HMAC-SHA-256 de l'association** (document, UUID, deux hashes), clé d'intégrité **versionnée** et distincte de la clé d'audit. Le worker ne voit jamais de clé.
  - Le worker relit le fichier produit : une technique ne compte que si l'UUID en est ré-extrait.
  - Si aucune technique ne s'applique, le document est refusé (`NO_CAPACITY`).
- L'UUID caché n'est jamais renvoyé par l'API. Seule la version **protégée** est téléchargeable ; l'original reste au serveur comme preuve.
- **Vérification** : exactement 4 résultats.
  - `INTACT` : UUID extrait, référence authentique (HMAC valide), SHA-256 identique au fichier livré.
  - `MODIFIED` : UUID extrait et référence authentique, mais fichier changé, ou deux identifiants différents.
  - `UNKNOWN_ID` : aucune référence authentique pour cet UUID.
  - `NOT_EXTRACTABLE` : aucun UUID.
  - Jamais « intègre » sans extraction réussie. Une référence dont le HMAC est faux (falsification en base) donne `UNKNOWN_ID` + alerte d'audit `SECURITY_ALERT` (SEC-AUD-04).
- L'historique des vérifications est **append-only** (droits `SELECT, INSERT` + triggers) et survit à la suppression du document.
- Un émetteur qui vérifie le fichier d'un autre émetteur n'apprend que le statut ; le document n'est révélé qu'au propriétaire, à l'admin et à l'analyste.
- Choix et mesures des techniques : [rapport comparatif](docs/rapport_comparatif_steganographie.md).

### Distribution individualisée (EF-11..16, EF-T3)
- Chaque destinataire (compte `DESTINATAIRE` actif, 10 au plus par requête) reçoit **sa propre copie** : watermark DCT à signal étalé + fingerprint QIM de 64 bits aléatoires, sans donnée personnelle, dans une couche graphique invisible (rendu identique au pixel près).
- Les graines de marquage sont dérivées de la clé d'intégrité (HMAC), jamais stockées, et transmises au worker par un fichier du répertoire privé du traitement.
- SHA-256 de chaque copie et **HMAC de l'association** distribution / document / destinataire / fingerprint / hash / date : une copie réattribuée en base n'est pas servie et déclenche `SECURITY_ALERT`.
- Le destinataire ne télécharge que sa copie (`404` sinon). Après révocation : `410`. La révocation exige une connexion de moins de 10 minutes et ne reprend pas les copies déjà téléchargées.
- Les distributions ne sont jamais supprimées (preuves) : seule la révocation est modifiable, une fois (droit par colonne + trigger).
- La vérification d'une copie exacte répond `INTACT` et désigne la distribution.
- **Limite** : les marques disparaissent si l'on supprime les images du PDF ou si on l'imprime puis le numérise ([mesures](docs/rapport_comparatif_steganographie.md)).
### Investigation (EF-17, EF-18, EF-T4, SEC-NR-02/03)
- L'analyste soumet un PDF suspect : contrôle d'intégrité, puis recherche du watermark et du fingerprint parmi les distributions du document identifié (sinon les 320 plus récentes, ou celles d'un document désigné par l'analyste).
- Niveau d'attribution :
  - `CONFIRMED` : identifiant caché **et** fingerprint concordants, HMAC valides, une seule distribution désignée ;
  - `PROBABLE` : indices cohérents mais incomplets, ou plusieurs destinataires désignés ;
  - `INCONCLUSIVE` : aucune distribution authentique désignée, ou indices contradictoires.
- Rapport PDF horodaté ; son SHA-256 est journalisé et scellé par HMAC. Un rapport ou un résultat modifié n'est pas servi.
- Réservé à `ANALYSTE` et `ADMIN` ; le fingerprint n'est visible que par eux.
- L'attribution est un résultat technique, pas une preuve juridique.

### Infrastructure WildFly
- TLS 1.3 strict, en-têtes CSP / HSTS / X-Frame-Options via scripts CLI Undertow.
- Cloisonnement des virtual hosts (contextes `/api` et racine séparés).
- Scan Gitleaks dans la CI — bloque tout push contenant un secret.

---

## Compilation et déploiement

### Prérequis
- JDK 25 (Temurin)
- Maven 3.9+
- Node.js 22+
- WildFly 42 (`$JBOSS_HOME` pointant sur l'installation)
- MySQL 8.4 LTS (ou Docker)

### Lancement du frontend

Depuis la racine du dépôt :

```bash
npm --prefix frontend ci
npm --prefix frontend run dev -- --host 127.0.0.1 --port 5173 --strictPort
```

- [Application intégrée](http://127.0.0.1:5173/connexion) — le serveur Vite relaie `/api` vers WildFly sur `localhost:8080`.
- [Atelier de développement](http://127.0.0.1:5173/atelier.html) — les quatre rôles sont accessibles sans API.

### Build complet

```bash
# Backend (compile + tests unitaires + test d'architecture + tests JPA sur H2 + worker PDF)
# "package" est nécessaire pour embarquer le worker dans le WAR (un simple "mvn test" saute le test du processus réel)
mvn -f backend/pom.xml clean package

# Frontend (PWA, après npm ci)
npm --prefix frontend run build
```

### Déploiement sur WildFly

```bash
# Développement
./deploy/deploy.sh dev

# Production
./deploy/deploy.sh prod
```

Les scripts CLI WildFly (`deploy/default-host.cli`, `deploy/add-api.cli`) configurent Undertow et les en-têtes de sécurité. Le déploiement du WAR `secureproof-api-1.0.war`, le routage de la PWA et la connexion à l'API restent à valider sur WildFly.

### Base de données (une fois par environnement, avant le premier déploiement du WAR)

```bash
# 1. DBA : schéma, migrations dans l'ordre, compte applicatif, droits et triggers
mysql -u root -p -e "CREATE DATABASE secureproof"
mysql -u root -p secureproof < backend/db/schema.sql
mysql -u root -p secureproof < backend/db/002_document_protection.sql
mysql -u root -p secureproof < backend/db/003_distributions.sql
mysql -u root -p secureproof < backend/db/004_analyses.sql
mysql -u root -p -e "CREATE USER 'secureproof_app'@'%' IDENTIFIED BY '<mot de passe fort>' REQUIRE SSL"
mysql -u root -p < backend/db/mysql-security.sql
# Base existante : appliquer seulement les migrations manquantes (002, 003, 004) puis relancer mysql-security.sql

# 2. Environnement de WildFly (secret store ou variables d'environnement du service)
export SECUREPROOF_DB_URL='jdbc:mysql://localhost:3306/secureproof?sslMode=REQUIRED&connectionTimeZone=UTC'
export SECUREPROOF_DB_USER=secureproof_app
export SECUREPROOF_DB_PASSWORD='<mot de passe fort>'

# 3. Pilote + datasource (WildFly démarré ; mysql-connector-j-9.3.0.jar dans le répertoire courant)
$JBOSS_HOME/bin/jboss-cli.sh --connect --file=deploy/add-datasource.cli --properties=deploy/db-dev.properties
```

### Variables d'environnement

| Variable | Description | Exemple |
|---|---|---|
| `JBOSS_HOME` | Répertoire d'installation WildFly 42 | `/opt/wildfly-42` |
| `WILDFLY_CONTROLLER` | Adresse du contrôleur de gestion | `remote+https://localhost:9993` |
| `SECUREPROOF_DB_URL` | URL JDBC lue par la datasource WildFly | `jdbc:mysql://…/secureproof?sslMode=VERIFY_IDENTITY&connectionTimeZone=UTC` |
| `SECUREPROOF_DB_USER` / `SECUREPROOF_DB_PASSWORD` | Compte MySQL applicatif (jamais commité) | `secureproof_app` / — |

---

## API REST

Base : `https://<host>/api` — toutes les erreurs sont au format `application/problem+json` (RFC 9457) avec un `requestId`.

| Méthode | Chemin | Rôle requis | Description |
|---|---|---|---|
| `GET` | `/health` | Public | Statut de l'application |
| `POST` | `/auth/login` | Public | `{email, password}` → cookie de session + `{user, csrfToken}` |
| `GET` | `/auth/me` | Connecté | `{user, csrfToken}` (restaurer la session après rechargement) |
| `POST` | `/auth/logout` | Connecté | Révoque la session, efface le cookie |
| `GET` | `/admin/users` | ADMIN | Liste des comptes |
| `POST` | `/admin/users` | ADMIN | `{email, password (12-128), role}` → création |
| `PATCH` | `/admin/users/{id}/role` | ADMIN | `{role}` — connexion récente exigée |
| `PATCH` | `/admin/users/{id}/status` | ADMIN | `{enabled}` — connexion récente exigée |
| `GET` | `/admin/audit?type=&actor=&outcome=&from=&to=&q=&limit=&offset=` | ADMIN | Journal d'audit filtré (récent d'abord) ; `from`/`to` en date ou instant UTC, `q` cherche dans le détail (EF-19) |
| `GET` | `/dashboard` | Tous | Indicateurs de traçabilité selon le rôle du compte (EF-20) |
| `GET` | `/admin/audit/verify` | ADMIN | Vérification de la chaîne HMAC |
| `POST` | `/documents?filename=…` | EMETTEUR, ADMIN | Import + protection (corps `application/pdf`) → `201`, `422 pdf-rejected`, `503` |
| `GET` | `/documents` | EMETTEUR, ADMIN | Documents de l'utilisateur connecté |
| `GET` | `/documents/{id}` | EMETTEUR, ADMIN | Métadonnées (propriétaire ou admin) |
| `GET` | `/documents/{id}/protected` | EMETTEUR, ADMIN | Téléchargement de la version protégée (propriétaire ou admin) |
| `GET` | `/documents/{id}/verifications` | EMETTEUR, ADMIN, ANALYSTE | Historique des vérifications (propriétaire ou admin) |
| `POST` | `/verifications` | EMETTEUR, ADMIN, ANALYSTE | Vérifie un PDF soumis (corps `application/pdf`) → `{status, …}` |
| `DELETE` | `/documents/{id}` | ADMIN | Suppression (fichiers et copies ; distributions révoquées, historique conservé) |
| `GET` | `/recipients` | EMETTEUR, ADMIN | Destinataires sélectionnables (`id`, `email`) |
| `POST` | `/documents/{id}/distributions` | EMETTEUR, ADMIN | `{recipientIds: […]}` → une copie marquée par destinataire (`201`, `400`, `409`) |
| `GET` | `/documents/{id}/distributions` | EMETTEUR, ADMIN, ANALYSTE | Historique des distributions et nombre de téléchargements |
| `GET` | `/distributions` | DESTINATAIRE | Ses propres copies |
| `GET` | `/distributions/{id}/copy` | DESTINATAIRE | Téléchargement de sa copie (`404`, `410` si révoquée) |
| `POST` | `/distributions/{id}/revoke` | EMETTEUR, ADMIN | Révocation (connexion récente exigée) |
| `POST` | `/analyses?documentId=` | ANALYSTE, ADMIN | Analyse d'un PDF suspect (corps `application/pdf`) → intégrité, niveau d'attribution, suspects |
| `GET` | `/analyses` et `/analyses/{id}` | ANALYSTE, ADMIN | Historique des analyses |
| `GET` | `/analyses/{id}/report` | ANALYSTE, ADMIN | Rapport d'investigation PDF |

### Contrat pour le frontend
- Axios : `withCredentials: true` (le cookie de session est envoyé automatiquement ; ne jamais stocker de jeton dans `localStorage`).
- Garder `csrfToken` **en mémoire** (store Zustand) et l'envoyer dans l'en-tête `X-CSRF-Token` sur chaque `POST` / `PUT` / `PATCH` / `DELETE`. Au chargement de l'application, appeler `GET /auth/me` pour le récupérer.
- `401` → retour à l'écran de connexion. `401` avec `type` finissant par `reauthentication-required` → redemander le mot de passe (`POST /auth/login`) puis rejouer l'action. `429` → respecter `Retry-After`.

## Configuration (propriétés système WildFly ou variables d'environnement)

Par défaut l'application est en mode **prod** : si un secret manque, le déploiement échoue (fail closed).

| Propriété (`-D…` / `/system-property=`) | Variable d'env. | Rôle |
|---|---|---|
| `secureproof.mode` | `SECUREPROOF_MODE` | `dev` autorise des clés éphémères et un admin au mot de passe généré (affiché dans les logs) |
| `secureproof.paseto.seed` | `SECUREPROOF_PASETO_SEED` | 32 octets base64 (`openssl rand -base64 32`) — signe les sessions. Fixe : la changer déconnecte tout le monde |
| `secureproof.audit.hmac-key` | `SECUREPROOF_AUDIT_HMAC_KEY` | 32 octets base64 — chaîne d'audit. **Ne jamais la changer** : le journal existant deviendrait invérifiable |
| `secureproof.admin.email` / `secureproof.admin.password` | `SECUREPROOF_ADMIN_EMAIL` / `…_PASSWORD` | Administrateur initial, créé au démarrage s'il n'existe pas (un compte existant n'est jamais modifié) |
| `secureproof.cors.allowed-origins` | `SECUREPROOF_CORS_ALLOWED_ORIGINS` | Origines autorisées pour les requêtes modifiant l'état (défaut : `https://secureproof.local,https://www.secureproof.local`) |
| `secureproof.storage.dir` | `SECUREPROOF_STORAGE_DIR` | Stockage privé des PDF (défaut : `${jboss.server.data.dir}/secureproof/documents`) |
| `secureproof.audit.anchor-file` | `SECUREPROOF_AUDIT_ANCHOR_FILE` | Fichier d'ancrage quotidien, sur un emplacement indépendant |
| `secureproof.integrity.hmac-key.v1`, `.v2`… | `SECUREPROOF_INTEGRITY_HMAC_KEY_V1`… | 32 octets base64 — HMAC des associations document/UUID/hashes. **Différente** de la clé d'audit. Rotation (tous les 90 jours) : ajouter `.v<N+1>`, passer la version courante à N+1 ; ne jamais retirer une ancienne version |
| `secureproof.integrity.current-key-version` | `SECUREPROOF_INTEGRITY_CURRENT_KEY_VERSION` | Version utilisée pour les nouveaux documents (défaut 1) ; toutes les versions 1..N doivent être configurées |
| `secureproof.storage.aes-key.v1`, `.v2`… | `SECUREPROOF_STORAGE_AES_KEY_V1`… | 32 octets base64 — chiffrement AES-256-GCM des PDF stockés (SEC-DATA-03). **Obligatoire**, distincte des clés HMAC ; ne jamais retirer une ancienne version |
| `secureproof.storage.current-key-version` | `SECUREPROOF_STORAGE_CURRENT_KEY_VERSION` | Version utilisée pour les nouveaux fichiers (défaut 1) |
| `secureproof.storage.accept-plaintext` | `SECUREPROOF_STORAGE_ACCEPT_PLAINTEXT` | `true` seulement pendant une transition : lit les fichiers écrits avant le chiffrement (ils ne sont pas rechiffrés) |
| `secureproof.engine.timeout-seconds` / `max-concurrent` / `max-queued` | … | Défauts 30 / 2 / 20 |
| `secureproof.engine.command-prefix` | `SECUREPROOF_ENGINE_COMMAND_PREFIX` | Lanceur bac à sable placé devant `java` (liste séparée par des virgules), vide par défaut |
| `secureproof.engine.work-dir` / `worker-jar` / `java` | … | Répertoire de travail (défaut `${jboss.server.temp.dir}/secureproof-engine`), jar du worker (défaut : celui du WAR), JVM à lancer |
| `secureproof.ratelimit.requests-per-minute` / `imports-per-minute` / `verifications-per-minute` / `distributions-per-minute` / `analyses-per-minute` | … | Défauts 100 / 5 / 10 / 5 / 5 |

Les secrets ne doivent jamais être commités (Gitleaks bloque la CI) ; en production, les fournir via le Credential Store Elytron ou des variables d'environnement.

**À ajuster côté Undertow pour le déploiement :**
- `max-post-size` du listener HTTPS ≥ 21 Mo (défaut WildFly : 10 Mo, trop petit pour des PDF de 20 Mo).
- CORS de l'hôte API : `Access-Control-Allow-Origin` doit renvoyer l'origine exacte du frontend (pas `*`, refusé par les navigateurs avec `Allow-Credentials: true`) et `Access-Control-Allow-Headers` doit inclure `x-csrf-token`.

### Lancer en local (dev)
```bash
# MySQL dans Docker, accessible uniquement depuis la machine
docker run -d --name sp-mysql -p 127.0.0.1:3306:3306 -e MYSQL_ROOT_PASSWORD='<root>' -e MYSQL_DATABASE=secureproof mysql:8.4
# puis les étapes 1 à 3 de « Base de données » ci-dessus (mysql via : docker exec -i sp-mysql mysql -uroot -p…)

mvn -f backend/pom.xml clean package
cp backend/secureproof-api/target/secureproof-api-1.0.war $JBOSS_HOME/standalone/deployments/
$JBOSS_HOME/bin/standalone.sh -Dsecureproof.mode=dev
# Le mot de passe de admin@secureproof.local est affiché dans le log au premier démarrage.
# En mode dev sans clés configurées, les clés sont éphémères : fixer SECUREPROOF_PASETO_SEED et
# SECUREPROOF_AUDIT_HMAC_KEY pour garder sessions et chaîne d'audit valides d'un redémarrage à l'autre,
# et SECUREPROOF_INTEGRITY_HMAC_KEY_V1 pour que les documents protégés restent vérifiables.
```

### Interface en développement

```bash
npm --prefix frontend install
npm --prefix frontend run dev
```

Ouvrir `http://localhost:5173` (et non `127.0.0.1`, refusé par le contrôle d'origine), avec WildFly sur le port 8080 en `secureproof.mode=dev`. Les écrans connexion, documents et import appellent l'API ; les autres ne sont pas encore raccordés.

## CI/CD

Le workflow GitHub Actions (`.github/workflows/ci.yml`) enchaîne :
1. **Gitleaks** — détection de secrets dans l'historique Git.
2. **Build + tests Java 25** — compilation Maven, tests unitaires, `EndpointSecurityArchitectureTest`, tests de persistance (Hibernate + H2 en mode MySQL, sur les vrais scripts SQL), tests du moteur PDF (corpus de PDF dangereux, invisibilité mesurée par rendu, robustesse) et lancement réel du worker isolé.
3. **Build PWA Vite** — compilation frontend TypeScript.

---

## Documents

- [Cahier des charges](docs/cahier_des_charges.pdf)
- [Recueil des besoins](docs/recueil_des_besoins.pdf)
- [Rapport comparatif PDFSteg / OPAC (EF-T1, EF-T2)](docs/rapport_comparatif_steganographie.md)
- [Cahier conceptuel](docs/cahier_conceptuel.pdf)
- [Guide du frontend](frontend/README.md)
