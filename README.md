# SecureProof

Plateforme de protection et de traçabilité de documents PDF par stéganographie, watermarking et fingerprinting.

## Équipe (Trinôme n°2)

| Membre | Email | Rôle |
|---|---|---|
| FOURATI Mahmoud | mahmoud.fourati@supcom.tn | Lead Dev Backend / Expert Crypto |
| ABDELHEDI Mohamed | abdelhedi.mohamed@supcom.tn | Dev Frontend PWA / Expert SRE |
| IBEN ROMDHANE Rayen | rayen.ibenromdhane@supcom.tn | Frontend PWA, CI/CD SecDevOps, déploiement WildFly |

---

## Architecture

```
secureproof/
├── backend/                       (Maven multi-modules)
│   ├── secureproof-common/        JAR — configuration, chargement des secrets, erreurs RFC 9457, rate limiting
│   ├── secureproof-pdf-engine/    JAR — validation des fichiers PDF (magic bytes, taille)
│   ├── secureproof-iam/           JAR — authentification PASETO v4.public + hachage Argon2id
│   ├── secureproof-audit/         JAR — journal d'audit append-only avec chaînage HMAC-SHA256
│   └── secureproof-api/           WAR — ressources JAX-RS, gestion d'erreurs RFC 9457
└── frontend/                      React 18 + TypeScript + Vite (PWA/SPA)
```

**Stack :** Java 25 · Jakarta EE 11 · WildFly 42 · MySQL 9.x (planifié) · React 18 + Vite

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
- **Limitation de débit** (D-02) : 100 requêtes/min/IP et 5 imports/min/utilisateur → `429` + `Retry-After`.

### Journal d'audit (secureproof-audit)
- **Append-only** : `CopyOnWriteArrayList` protégé par `ReentrantLock` — aucune suppression possible sans rupture de chaîne.
- **Chaînage HMAC-SHA256** : chaque entrée couvre ses propres champs + le HMAC de l'entrée précédente → insertion, modification ou suppression rompent la chaîne, détectée par `verifyChain()`.
- **LogSanitizer** : neutralise les injections CRLF (`\r\n` → `[CRLF]`) et masque les valeurs sensibles (mots de passe, tokens, secrets) avant écriture dans le journal.
- Chaque entrée contient compte, action, résultat, horodatage UTC, **IP et identifiant de requête** ; champs encodés avec leur longueur avant HMAC.
- Clé HMAC lue depuis la configuration ; vérification quotidienne de la chaîne et ancrage de la tête dans un fichier indépendant (`AuditIntegrityJob`).

### Gestion des erreurs
- `GlobalExceptionMapper` : unique point d'entrée pour toutes les exceptions JAX-RS.
- Format **RFC 9457 Problem Details** (`application/problem+json`) avec `type`, `title`, `status`, `detail`, `instance`.
- Aucune stack trace, requête SQL, chemin interne ou indice d'énumération n'est renvoyé au client.

### Validation des fichiers PDF
- Vérification des magic bytes `%PDF-` et limitation de taille à 20 Mio, lecture bornée (pas d'épuisement mémoire).
- Calcul SHA-256 de l'original ; stockage privé sous un nom UUID aléatoire, hors racine web (I-02). Le nom fourni par l'utilisateur n'est qu'une métadonnée nettoyée.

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

### Build complet

```bash
# Backend (compile + tests unitaires + test d'architecture)
mvn -f backend/pom.xml clean package

# Frontend (PWA)
npm --prefix frontend install
npm --prefix frontend run build
```

### Déploiement sur WildFly

```bash
# Développement
./deploy/deploy.sh dev

# Production
./deploy/deploy.sh prod
```

Les scripts CLI WildFly (`deploy/default-host.cli`, `deploy/add-api.cli`) configurent Undertow, les en-têtes de sécurité et déploient le WAR `secureproof-api.war`.

### Variables d'environnement

| Variable | Description | Exemple |
|---|---|---|
| `JBOSS_HOME` | Répertoire d'installation WildFly 42 | `/opt/wildfly-42` |
| `WILDFLY_CONTROLLER` | Adresse du contrôleur de gestion | `remote+https://localhost:9993` |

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
| `GET` | `/admin/audit?limit=&offset=` | ADMIN | Journal d'audit (récent d'abord) |
| `GET` | `/admin/audit/verify` | ADMIN | Vérification de la chaîne HMAC |
| `POST` | `/documents?filename=…` | EMETTEUR, ADMIN | Import PDF (corps `application/pdf`) |
| `GET` | `/documents` | EMETTEUR, ADMIN | Documents de l'utilisateur connecté |
| `GET` | `/documents/{id}` | EMETTEUR, ADMIN | Métadonnées (propriétaire ou admin) |
| `GET` | `/documents/{id}/verify` | EMETTEUR, ADMIN | Référence d'intégrité (propriétaire ou admin) |
| `DELETE` | `/documents/{id}` | ADMIN | Suppression |

### Contrat pour le frontend
- Axios : `withCredentials: true` (le cookie de session est envoyé automatiquement ; ne jamais stocker de jeton dans `localStorage`).
- Garder `csrfToken` **en mémoire** (store Zustand) et l'envoyer dans l'en-tête `X-CSRF-Token` sur chaque `POST` / `PUT` / `PATCH` / `DELETE`. Au chargement de l'application, appeler `GET /auth/me` pour le récupérer.
- `401` → retour à l'écran de connexion. `401` avec `type` finissant par `reauthentication-required` → redemander le mot de passe (`POST /auth/login`) puis rejouer l'action. `429` → respecter `Retry-After`.

## Configuration (propriétés système WildFly ou variables d'environnement)

Par défaut l'application est en mode **prod** : si un secret manque, le déploiement échoue (fail closed).

| Propriété (`-D…` / `/system-property=`) | Variable d'env. | Rôle |
|---|---|---|
| `secureproof.mode` | `SECUREPROOF_MODE` | `dev` autorise des clés éphémères et un admin au mot de passe généré (affiché dans les logs) |
| `secureproof.paseto.seed` | `SECUREPROOF_PASETO_SEED` | 32 octets base64 (`openssl rand -base64 32`) — signe les sessions |
| `secureproof.audit.hmac-key` | `SECUREPROOF_AUDIT_HMAC_KEY` | 32 octets base64 — chaîne d'audit |
| `secureproof.admin.email` / `secureproof.admin.password` | `SECUREPROOF_ADMIN_EMAIL` / `…_PASSWORD` | Administrateur initial |
| `secureproof.cors.allowed-origins` | `SECUREPROOF_CORS_ALLOWED_ORIGINS` | Origines autorisées pour les requêtes modifiant l'état (défaut : `https://secureproof.local,https://www.secureproof.local`) |
| `secureproof.storage.dir` | `SECUREPROOF_STORAGE_DIR` | Stockage privé des PDF (défaut : `${jboss.server.data.dir}/secureproof/documents`) |
| `secureproof.audit.anchor-file` | `SECUREPROOF_AUDIT_ANCHOR_FILE` | Fichier d'ancrage quotidien, sur un emplacement indépendant |
| `secureproof.ratelimit.requests-per-minute` / `imports-per-minute` | … | Défauts 100 / 5 |

Les secrets ne doivent jamais être commités (Gitleaks bloque la CI) ; en production, les fournir via le Credential Store Elytron ou des variables d'environnement.

**À ajuster côté Undertow pour le déploiement :**
- `max-post-size` du listener HTTPS ≥ 21 Mo (défaut WildFly : 10 Mo, trop petit pour des PDF de 20 Mo).
- CORS de l'hôte API : `Access-Control-Allow-Origin` doit renvoyer l'origine exacte du frontend (pas `*`, refusé par les navigateurs avec `Allow-Credentials: true`) et `Access-Control-Allow-Headers` doit inclure `x-csrf-token`.

### Lancer en local (dev)
```bash
mvn -f backend/pom.xml clean package
cp backend/secureproof-api/target/secureproof-api.war $JBOSS_HOME/standalone/deployments/
$JBOSS_HOME/bin/standalone.sh -Dsecureproof.mode=dev
# Le mot de passe de admin@secureproof.local est affiché dans le log au démarrage.
```

## CI/CD

Le workflow GitHub Actions (`.github/workflows/ci.yml`) enchaîne :
1. **Gitleaks** — détection de secrets dans l'historique Git.
2. **Build + tests Java 25** — compilation Maven, tests unitaires, `EndpointSecurityArchitectureTest`.
3. **Build PWA Vite** — compilation frontend TypeScript.

---

## Documents

- [Cahier des charges](docs/cahier_des_charges.pdf)
- [Recueil des besoins](docs/recueil_des_besoins.pdf)
- [Cahier conceptuel](docs/cahier_conceptuel.pdf)
