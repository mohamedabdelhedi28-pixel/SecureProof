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
- **PASETO v4.public** (Ed25519, natif Java 25) pour les jetons stateless — pas de JWT, pas d'algorithme `none`, pas de confusion RS/HS.
- **Pre-Authentication Encoding (PAE)** : lie l'en-tête `v4.public.` au payload avant signature — un jeton ne peut pas être réinterprété sous un autre type de PASETO.
- **Argon2id** (m=12 288 Ko, t=3, p=1 — seuil OWASP minimum) pour le hachage des mots de passe côté serveur.
- Comparaison de hash en temps constant via `MessageDigest.isEqual()`.
- Réponse identique pour « email inconnu » et « mot de passe erroné » — prévention de l'énumération de comptes.

### Contrôle d'accès
- `@RolesAllowed` / `@PermitAll` / `@DenyAll` obligatoires sur chaque endpoint (enforcement par test d'architecture `EndpointSecurityArchitectureTest.java`).
- **`OwnershipGuard.requireOwner()`** : vérification côté serveur que l'utilisateur authentifié est bien propriétaire de la ressource demandée — protection anti-IDOR / anti-BOLA.
- Rôles : `ADMIN`, `SUBMITTER`, `VERIFIER`.

### Journal d'audit (secureproof-audit)
- **Append-only** : `CopyOnWriteArrayList` protégé par `ReentrantLock` — aucune suppression possible sans rupture de chaîne.
- **Chaînage HMAC-SHA256** : chaque entrée couvre ses propres champs + le HMAC de l'entrée précédente → insertion, modification ou suppression rompent la chaîne, détectée par `verifyChain()`.
- **LogSanitizer** : neutralise les injections CRLF (`\r\n` → `[CRLF]`) et masque les valeurs sensibles (mots de passe, tokens, secrets) avant écriture dans le journal.
- Clé HMAC générée aléatoirement au démarrage. **TODO** : dériver depuis Elytron Credential Store.

### Gestion des erreurs
- `GlobalExceptionMapper` : unique point d'entrée pour toutes les exceptions JAX-RS.
- Format **RFC 9457 Problem Details** (`application/problem+json`) avec `type`, `title`, `status`, `detail`, `instance`.
- Aucune stack trace, requête SQL, chemin interne ou indice d'énumération n'est renvoyé au client.

### Validation des fichiers PDF
- Vérification des magic bytes `%PDF-` et limitation de taille à 20 Mio (module `secureproof-pdf-engine`).
- Calcul SHA-256 du contenu à l'upload pour l'intégrité future.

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

Base : `https://<host>/api`

| Méthode | Chemin | Rôle requis | Description |
|---|---|---|---|
| `POST` | `/auth/register` | Public | Création de compte (rôle SUBMITTER par défaut) |
| `POST` | `/auth/login` | Public | Authentification → jeton PASETO v4.public |
| `GET` | `/health` | Public | Statut de l'application |
| `POST` | `/documents?filename=…` | SUBMITTER, ADMIN | Upload PDF (corps `application/octet-stream`) |
| `GET` | `/documents` | SUBMITTER, ADMIN | Liste des documents de l'utilisateur connecté |
| `GET` | `/documents/{id}` | SUBMITTER, VERIFIER, ADMIN | Métadonnées d'un document |
| `GET` | `/documents/{id}/verify` | SUBMITTER, VERIFIER, ADMIN | Vérification d'intégrité (SHA-256) |
| `DELETE` | `/documents/{id}` | ADMIN | Suppression d'un document |

**Authentification :** `Authorization: Bearer <token>` dans chaque requête protégée.

---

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
