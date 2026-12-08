# Fiche d'Attribution, d'Intégrité Académique et d'Usage de l'IA

## 1. Identification de l'Équipe & Rôles

- **Établissement :** École Supérieure des Communications de Tunis (SUP'COM)
- **Année universitaire :** 2026–2027
- **Groupe :** Trinôme 2
- **Nom de l'Application Métier :** SecureProof

### Membres de l'équipe :

1. **FOURATI Mahmoud**
   - Email : mahmoud.fourati@supcom.tn
   - Rôle principal : Dev Frontend PWA / Expert SRE

2. **ABDELHEDI Mohamed**
   - Email : abdelhedi.mohamed@supcom.tn
   - Rôle principal : Lead Dev Backend / Expert Crypto

3. **IBEN ROMDHANE Rayen**
   - Email : rayen.ibenromdhane@supcom.tn
   - Rôle principal : Frontend PWA React, pipeline CI/CD SecDevOps, déploiement WildFly, tests transversaux

---

## 2. Déclaration d'Intégrité et d'Anti-Plagiat

Par la présente, nous certifions sur l'honneur que :

- L'architecture, la conception logicielle et l'implémentation métier de l'application SecureProof sont le fruit de notre propre travail d'équipe.
- Aucun copier-coller de code, de diagrammes ou de documentations provenant d'un autre groupe de l'atelier n'a été effectué.
- Toute source externe (bibliothèques open-source, articles de recherche et documentation technique, notamment WildFly/Jakarta EE/PASETO) est correctement citée dans la documentation technique.

---

## 3. Déclaration de l'Usage des Intelligences Artificielles (IA)

Conformément aux directives de l'atelier, nous déclarons les utilisations des outils d'intelligence artificielle dans le cadre du développement de SecureProof.

L'utilisation de l'IA est limitée à l'assistance à la réflexion, à la relecture critique, à la structuration et au débogage. Elle ne remplace pas le travail intellectuel et technique réalisé par les membres de l'équipe.

### 3.1. Tableau de transparence IA

| Composant / Phase | IA utilisée | % estimé | Rôle précis & Vérifications |
|---|---|---:|---|
| Phase 1 : Exigences (SRE) | Claude Sonnet 4.6 | 30 % | Relecture critique du cahier des charges. Vérifié par l'équipe. |
| Phase 2 : Threat Modelling | ChatGPT (GPT-6) | 50 % | Assistance modélisation STRIDE / OWASP Risk Rating. Chaque contre-mesure relue et validée individuellement. |
| Phase 3 : Amorçage CI/CD & Squelette | Claude Sonnet 4.6 | 25 % | Structure Maven multi-modules Java 25, workflow GitHub Actions (Gitleaks + test d'architecture), scripts WildFly CLI, squelette Vite/React/TypeScript. |
| Sprint 2 — Module IAM | Claude Sonnet 4.6 | 40 % | Structuration des classes PASETO v4.public (Ed25519), Argon2id, InMemoryIdentityStore, PasetoAuthFilter. Paramètres Argon2id vérifiés sur recommandations OWASP ; implémentation PAE relue contre la spécification PASETO RFC. |
| Sprint 2 — Module Audit | Claude Sonnet 4.6 | 35 % | Structuration ChainedAuditService (chaînage HMAC-SHA256), LogSanitizer (patterns CRLF / données sensibles). Logique de chaînage vérifiée manuellement sur les tests d'intégrité. |
| Sprint 2 — GlobalExceptionMapper | Claude Sonnet 4.6 | 30 % | Mise en forme RFC 9457, structure des champs Problem Details. Contenu vérifié contre le RFC 9457. |
| Sprint 2 — DocumentResource | Claude Sonnet 4.6 | 25 % | Structure des endpoints REST, intégration OwnershipGuard, appels audit. Anti-IDOR vérifié contre OWASP API Security Top 10 (BOLA/IDOR). |
| Sprint 3 — Backend sécurité (phase 1) | Claude Opus 5.5  | 35 % | Module `secureproof-common`, session cookie HttpOnly + CSRF, refus par défaut (`AuthorizationFeature`), verrouillage S-01, rate limiting D-02, clés hors code, gestion des comptes admin, stockage privé PDF, correction IDOR `/verify`. Vérifié par 105 tests unitaires et 36 scénarios de bout en bout sur WildFly 42 (cahier conceptuel §4.6). |
| Sprint 3 — Backend persistance (phase 2) | Claude Opus 5.5  | 30% | Persistance JPA/MySQL (comptes, documents, audit, sessions révoquées, verrous de connexion), scripts SQL `backend/db` (schéma, droits minimaux, triggers append-only), datasource WildFly sans identifiant en clair (`deploy/add-datasource.cli`). Vérifié par 143 tests unitaires (dont tests JPA sur H2 avec le vrai schéma), 36 scénarios de bout en bout sur WildFly 42 + MySQL 8.4, 13 contrôles de survie au redémarrage et 13 contrôles de droits MySQL. |
| Sprint 3 — Backend moteur PDF (phase 3) | Claude Opus 5.5  | 40% | Worker PDF isolé en processus séparé (`secureproof-pdf-worker`, PDFBox) : validation structurelle, stéganographie PDFSteg + OPAC, limites mémoire/temps, file bornée. Clés HMAC d'intégrité versionnées, 4 statuts de vérification, migration `002_document_protection.sql`, endpoints de téléchargement et de vérification, rapport comparatif EF-T1/T2. Vérifié par 202 tests unitaires (dont lancement réel du worker, invisibilité mesurée par rendu, corpus de PDF dangereux), 36 + 46 scénarios de bout en bout sur WildFly 42 + MySQL 8.4. |
| Sprint 3 — Backend distribution (phase 4) | Claude Opus 5.5, Claude Sonnet 5.5 | 35% | Watermark DCT et fingerprint QIM dans le worker isolé, distribution par destinataire (EF-11..16), HMAC des associations fingerprint/destinataire (EF-T3), migration `003_distributions.sql`, endpoints de distribution, téléchargement et révocation, mesures de robustesse EF-T2. Vérifié par les tests unitaires et par des scénarios de bout en bout sur WildFly 42 + MySQL 8.4. |
| Sprint 3 — Backend investigation (phase 5) | Claude Sonnet 5.5 | 40% | Analyse d'un PDF suspect, classement confirmé / probable / non concluant (EF-17, SEC-NR-03), rapport PDF scellé (EF-T4, SEC-NR-02), historique, migration `004_analyses.sql`, restriction du fingerprint à l'analyste et à l'admin (SEC-AUTHZ-05). Vérifié par les tests unitaires et par des scénarios de bout en bout sur WildFly 42 + MySQL 8.4. |
| Sprint 3 — Finalisation backend (phase 6) | Claude Sonnet 5.5 | 35% | Audit filtré (EF-19), tableau de bord par rôle (EF-20), chiffrement AES-256-GCM des PDF (SEC-DATA-03), refus des mots de passe courants (SEC-AUTH-04), alerte sur refus répétés (SEC-AUD-04), retrait du droit UPDATE sur les documents (SEC-INT-01), matrice des exigences. Vérifié par les tests unitaires et par des scénarios de bout en bout sur WildFly 42 + MySQL 8.4. |
| Raccordement frontend / backend | Claude Sonnet 5.5 | 30% | Session par cookie HttpOnly et jeton CSRF, quatre rôles, retrait de l'inscription publique, statut protégé des documents. Vérifié dans un navigateur sur le backend réel. |
| Développement Frontend | ChatGPT (GPT-6) | 60 % | Implémentation de l'interface et raccordement frontend/backend. Authentification par cookie de session HttpOnly, protection CSRF, intégration des API métier, tests navigateur locaux et documentation. |

### 3.2. Prompts clés — Sprint 2

**Prompt IAM :**
> Nous implémentons PASETO v4.public en Java 25 (Jakarta EE 11 / WildFly 42). Génère la structure du Pre-Authentication Encoding (PAE) conforme à la spécification PASETO, le provider Ed25519 `@ApplicationScoped` CDI avec `@PostConstruct` pour la génération de clé, et le ContainerRequestFilter avec `@Priority(AUTHENTICATION)`. Les paramètres Argon2id doivent respecter le seuil OWASP minimum (m=12 288 Ko, t=3, p=1) via BouncyCastle.

**Prompt Audit :**
> Génère un service CDI `@ApplicationScoped` de journalisation append-only avec chaînage HMAC-SHA256 (clé aléatoire 256 bits) conforme aux exigences de non-répudiation. Chaque entrée doit couvrir tous ses champs plus le HMAC précédent, et `verifyChain()` doit détecter toute altération. Inclure un LogSanitizer qui neutralise les injections CRLF et masque les valeurs sensibles (mots de passe, tokens, Bearer headers) avant écriture.

### 3.3. Vérifications de sécurité effectuées sur le code assisté par IA

- **PASETO PAE** : relecture ligne à ligne contre la spécification PASETO v4 (https://github.com/paseto-standard/paseto-spec). Encodage little-endian 64 bits du nombre de pièces et de leur longueur confirmé.
- **Argon2id** : paramètres vérifiés contre les recommandations OWASP Password Storage Cheat Sheet (configuration « MINIMUM » : m≥12288, t≥3, p=1).
- **Comparaison en temps constant** : utilisation de `MessageDigest.isEqual()` pour le HMAC et le hash Argon2id — vérifiée comme résistante aux attaques temporelles.
- **Anti-énumération** : dummy hash effectué même si l'email est inconnu lors de l'authentification — comportement vérifié dans `InMemoryIdentityStore.authenticate()`.
- **Anti-IDOR** : `OwnershipGuard.requireOwner()` vérifie que le principal authentifié est propriétaire de la ressource ou admin — couverture testée manuellement.
- **LogSanitizer** : tests unitaires `LogSanitizerTest.java` couvrent les cas CRLF, password=, Bearer token, et entrée nulle.

---

## 4. Sources & Références Techniques

- Spécification PASETO v4 : https://github.com/paseto-standard/paseto-spec
- OWASP Password Storage Cheat Sheet : https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html
- OWASP API Security Top 10 (BOLA/IDOR) : https://owasp.org/www-project-api-security/
- RFC 9457 — Problem Details for HTTP APIs
- BouncyCastle Argon2 API : https://www.bouncycastle.org/documentation/documentation/
- WildFly 42 / RESTEasy documentation

---

## 5. Signatures des membres

En inscrivant nos noms ci-dessous dans le commit de validation, nous signons électroniquement ce document et nous engageons sur l'exactitude des informations fournies.

- **FOURATI Mahmoud** : Engagé / Date : 11-11-2026
- **ABDELHEDI Mohamed** : Engagé / Date : 11-11-2026
- **IBEN ROMDHANE Rayen** : Engagé / Date : 11-11-2026

Sprint 2 — mise à jour : 30-11-2026

---

**Note :** Ce document est mis à jour à chaque sprint afin de refléter les contributions de l'équipe et les utilisations des outils d'IA.
