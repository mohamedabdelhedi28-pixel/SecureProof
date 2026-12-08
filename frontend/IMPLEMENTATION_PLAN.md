# SecureProof — Plan d’implémentation frontend

Le §15 décrit le raccordement après la finalisation backend sur `origin/main`. Les §§1 à 14 conservent les décisions et vérifications des cinq phases frontend précédentes.

Phase 1 · 7 décembre 2026 · Révision locale `707ce90` sur `main`

## 1. État du dépôt et périmètre

Le dépôt était propre au début de l’analyse. L’état ci-dessous provient d’une lecture statique des trois PDF, de la figure 4.1 du cahier conceptuel, du code et des tests backend, du squelette frontend, de la CI et des scripts WildFly. Les réponses HTTP, les autorisations effectives et la configuration de l’instance WildFly restent à vérifier sur une instance de test. Cette phase produit uniquement ce plan. Les modifications d’implémentation ultérieures se limitent à `frontend/`. Le backend, les PDF conceptuels, les scripts de déploiement et les workflows GitHub sont des sources en lecture seule. Les opérations Git distantes, les commits et les modifications d’attribution Git restent hors périmètre. [README](../README.md) · [Cahier des charges](../docs/cahier_des_charges.pdf) · [Recueil des besoins](../docs/recueil_des_besoins.pdf) · [Cahier conceptuel](../docs/cahier_conceptuel.pdf)

| Zone | État observé |
| --- | --- |
| Frontend | React 18, TypeScript strict, Vite 6 et `vite-plugin-pwa`. React Router 6, Axios et Zustand sont déclarés. `App.tsx` affiche un titre et une description. Le manifeste est en mode standalone avec une liste d’icônes vide. Vite dirige `/api` vers localhost:8080. Le dépôt ne contient ni lockfile npm ni suite de tests frontend. |
| API et IAM | WAR Jakarta EE 11 compilé pour Java 25, contexte `/api`. Trois ressources JAX-RS et huit opérations explicites. Comptes et métadonnées en mémoire, authentification PASETO Bearer, annotation de rôle par opération et contrôle d’appartenance sur la lecture de détail. |
| Moteur PDF | Validateur de taille et de signature `%PDF-`. La ressource d’import calcule le SHA-256 et enregistre les métadonnées. Les octets du PDF ne sont pas conservés. |
| Audit | Service CDI en mémoire, ajout seul via l’interface et chaînage HMAC-SHA256 avec clé générée au démarrage. Les appels applicatifs concernent l’import, la consultation de l’empreinte et la suppression. |
| CI et exploitation | Gitleaks, tests/build Maven et build TypeScript/Vite avec publication d’artefacts. Les tests backend portent sur les annotations, les jetons, le hachage des mots de passe, l’audit et la validation PDF. La CI n’exerce aucun parcours navigateur ni aucune autorisation sur un WAR déployé. |

Sources techniques · [Frontend](package.json) · [Vite](vite.config.ts) · [Application](src/App.tsx) · [POM](../backend/pom.xml) · [CI](../.github/workflows/ci.yml) · [Déploiement](../deploy/deploy.sh)

**Intégrité académique.** ChatGPT (GPT-6) a assisté l’inventaire, la relecture des exigences et la structuration de ce plan. Cette contribution concerne la planification frontend. Aucun pourcentage de contribution ni aucune validation par l’équipe ne sont déclarés ici. L’équipe pourra rattacher cette trace à la fiche d’attribution lors de sa revue. [Fiche d’attribution](../ATTRIBUTION.md#3-déclaration-de-lusage-des-intelligences-artificielles-ia)

## 2. Produit et exigences fonctionnelles

SecureProof organise la protection et la distribution de PDF confidentiels. Le flux cible calcule l’empreinte SHA-256 de l’original, insère un UUID stéganographique, enregistre l’empreinte de la version protégée et produit une copie marquée par destinataire. Chaque copie finale a sa propre empreinte et sa référence de distribution. En cas de fuite suspectée, le serveur vérifie les associations authentifiées par HMAC, compare les versions et corrèle les marqueurs. L’interface présente séparément l’intégrité binaire et la confiance d’attribution. La révocation ferme les accès futurs à la copie sur la plateforme. Les fichiers déjà téléchargés restent chez leurs destinataires. [Cahier des charges §§1.3, 2.2–2.4](../docs/cahier_des_charges.pdf) · [Cahier conceptuel §§4.4.4–4.5, figure 4.1](../docs/cahier_conceptuel.pdf)

Le tableau reprend les priorités du recueil. M signifie Must et S signifie Should. [Recueil §5](../docs/recueil_des_besoins.pdf)

| ID | Priorité | Exigence et conséquence pour le frontend | Couverture du code actuel |
| --- | --- | --- | --- |
| EF-01 | M | Authentification d’un utilisateur enregistré avec redirection selon son rôle. | Login Bearer présent, session cible absente. |
| EF-02 | M | Création, modification, désactivation de comptes et attribution de rôle par l’administrateur. | Auto-inscription publique d’un `SUBMITTER` uniquement. |
| EF-03 | M | Importer un PDF avec contrôles de sélection, transfert et retour serveur. | Upload et création d’une référence en mémoire. Persistance et contrôles PDF complets absents. |
| EF-04 | M | Calculer et présenter le SHA-256 original. | Empreinte calculée à l’import et retournée sous `sha256`. |
| EF-05 | M | Générer un UUID unique par document importé. | UUID de l’enregistrement généré. UUID intégré au fichier absent. |
| EF-06 | M | Dissimuler l’UUID et valider PDFSteg et OPAC sur un corpus. | Absent. |
| EF-07 | M | Calculer et enregistrer le SHA-256 de la version protégée. | Absent. |
| EF-08 | M | Extraire l’UUID d’un document soumis. | Absent. |
| EF-09 | M | Retrouver la référence depuis l’UUID extrait. | Absent. La recherche actuelle prend un identifiant API saisi ou déjà connu. |
| EF-10 | M | Comparer l’empreinte soumise et afficher « Intègre », « Modifié », « Identifiant inconnu » ou « Non extractible ». | Lecture d’une référence avec `REGISTERED`. Comparaison et verdicts absents. |
| EF-11 | M | Sélectionner un ou plusieurs destinataires autorisés. | Absent. |
| EF-12 | M | Insérer un watermark invisible dans chaque copie et valider les performances. | Absent. DCT reste une hypothèse expérimentale. |
| EF-13 | M | Générer un fingerprint par distribution, lié au destinataire, au document et à la date. | Absent. QIM reste une hypothèse expérimentale. |
| EF-14 | M | Enregistrer et, selon le droit d’accès, présenter le SHA-256 de chaque copie finale. | Absent. |
| EF-15 | M | Donner accès à la seule copie attribuée au destinataire. | Absent. |
| EF-16 | S | Révoquer explicitement l’accès futur à une distribution. | Absent. |
| EF-17 | M | Soumettre un PDF suspect et consulter l’attribution « Confirmé », « Probable » ou « Non concluant ». | Absent. |
| EF-18 | S | Consulter l’historique des distributions et des vérifications. | Absent. |
| EF-19 | M | Consulter le journal d’audit avec filtres. | Service interne partiel. Contrat de consultation absent. |
| EF-20 | S | Afficher des indicateurs de traçabilité adaptés au rôle et au périmètre des données. | Comptage de la liste personnelle dérivable. Indicateurs métier agrégés absents. |
| EF-T1 | M | Comparer PDFSteg et OPAC sur l’extraction, l’invisibilité, la capacité, les performances et la compatibilité. | Absent. Livrable expérimental de l’équipe moteur. |
| EF-T2 | M | Mesurer séparément la robustesse après recompression, conversion, impression/numérisation et suppression des métadonnées. | Absent. Les mesures conditionnent les affirmations de l’interface. |
| EF-T3 | M | Authentifier les associations UUID–empreinte et fingerprint–destinataire par HMAC-SHA-256, avec rotation à 90 jours et versions historiques. | Absent pour ces associations. Le HMAC d’audit couvre un autre usage. |
| EF-T4 | S | Corréler plusieurs marqueurs à l’historique et exporter un rapport d’investigation PDF. | Absent. |

En consultation de référence, l’interface emploiera « Empreinte enregistrée » pour `REGISTERED`. Dans le flux cible, « Intègre » résulte d’une référence connue, d’une association HMAC valide et d’une comparaison binaire concluante. « Confirmé » exige la concordance de l’UUID et du fingerprint et la validation des HMAC. Les états « Probable » et « Non concluant » expriment les limites des indices. L’absence d’extraction peut coexister avec une investigation non concluante. Les deux résultats ont leur propre libellé et une courte interprétation. [Recueil EF-10, EF-17, SEC-INT-03/05, SEC-NR-03](../docs/recueil_des_besoins.pdf) · [Cahier conceptuel §4.4.6](../docs/cahier_conceptuel.pdf)

## 3. Rôles et permissions

| Acteur cible | Accès prévu par les exigences | Relation avec les rôles du code |
| --- | --- | --- |
| Visiteur | Écran de connexion. Le backend actuel expose aussi l’inscription et la santé. L’inscription publique est réservée au mode de démonstration tant que le modèle d’administration des comptes reste la cible. | Anonyme sur les méthodes `@PermitAll`. |
| Administrateur · `ADMIN` | Tableau de bord d’administration, comptes et rôles, audit filtré. Accès aux analyses autorisé par SEC-AUTHZ-05, dans le périmètre défini par le serveur. | `ADMIN` possède les opérations documentaires indiquées ci-dessous et une dérogation au contrôle du propriétaire sur le détail. Les API d’administration, d’audit et d’analyse sont absentes. |
| Émetteur · `EMETTEUR` | Importer, consulter et protéger ses documents, vérifier les PDF autorisés, distribuer à des destinataires autorisés, consulter l’historique et révoquer ses distributions. | `SUBMITTER` couvre l’import, la liste personnelle et le détail de ses propres documents. |
| Destinataire · `DESTINATAIRE` | Consulter ses attributions et télécharger sa copie tant que l’accès reste actif. Le fingerprint, les associations privées et les analyses sont hors de son périmètre. | Rôle et API absents. |
| Analyste de sécurité · `ANALYSTE` | Soumettre un PDF suspect, consulter les résultats et rapports autorisés, exploiter les indices de distribution et exporter le rapport si l’API le permet. | `VERIFIER` est un rôle technique distinct. Il n’a ni espace d’investigation ni moyen d’obtention par les routes publiques actuelles. |
| Administrateur système | Gestion WildFly via une interface filtrée et des identifiants d’exploitation dédiés. | Hors de la SPA. |

| Opération documentaire du code | Anonyme | `SUBMITTER` | `VERIFIER` | `ADMIN` |
| --- | --- | --- | --- | --- |
| Importer | Refus prévu | Oui | Refus prévu | Oui |
| Lister | Refus prévu | Ses documents | Refus prévu | Ses documents |
| Lire le détail par ID | Refus prévu | Propriétaire | Propriétaire | Tout document par ID |
| Lire l’empreinte par ID via `/verify` | Refus prévu | Tout enregistrement existant selon le code | Idem | Idem |
| Supprimer par ID | Refus prévu | Refus prévu | Refus prévu | Tout enregistrement existant |

Les permissions du code reflètent les annotations et les contrôles explicites. Leur application par le runtime reste un critère bloquant. Les rôles cibles seront installés à partir du futur contrat serveur. Le mapping `SUBMITTER` vers un libellé d’émetteur est limité à la navigation de démonstration. `VERIFIER` reçoit un accueil informatif sans privilèges d’analyste. [Cahier des charges §2.1](../docs/cahier_des_charges.pdf) · [Recueil §§4, 9.2 et 9.10](../docs/recueil_des_besoins.pdf) · [UserRole](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/model/UserRole.java) · [DocumentResource](../backend/secureproof-api/src/main/java/tn/supcom/secureproof/api/resource/DocumentResource.java) · [OwnershipGuard](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/guard/OwnershipGuard.java)

## 4. Inventaire REST exhaustif

Le contexte du WAR est `/api` et `@ApplicationPath("/")` place les ressources directement sous ce contexte. Le tableau couvre les huit méthodes annotées. Les mécanismes HTTP automatiques du conteneur, dont les prérequêtes CORS, restent des éléments à vérifier au déploiement. Les réponses de succès avec un corps sont en `application/json`. Les routes documents exigent `Authorization: Bearer <token>` selon le contrat d’authentification déclaré. [jboss-web.xml](../backend/secureproof-api/src/main/webapp/WEB-INF/jboss-web.xml) · [JaxRsApplication](../backend/secureproof-api/src/main/java/tn/supcom/secureproof/api/JaxRsApplication.java) · [PasetoAuthFilter](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/filter/PasetoAuthFilter.java)

Les types ci-dessous décrivent les corps constatés. « Implémenté » qualifie le contrat REST étroit visible dans le code. « Partiel » signale un parcours documenté incomplet. Le tableau §9 couvre les capacités manquantes.

| Méthode et chemin | But | Rôle et authentification | Paramètres et corps | Réponse de succès | Échecs et état |
| --- | --- | --- | --- | --- | --- |
| `POST /api/auth/register` | Créer un compte `SUBMITTER` et émettre un jeton. | Public, `@PermitAll`. | JSON `{email: string, password: string}`. | `201` `TokenResponse`. | `409` sur conflit d’inscription. **Partiel** pour la gestion des comptes et la politique de session. |
| `POST /api/auth/login` | Authentifier et émettre un jeton. | Public, `@PermitAll`. | JSON `{email: string, password: string}`. | `200` `TokenResponse`. | `401` uniforme pour un mot de passe incorrect ou un compte inconnu. **Partiel** pour la session cible. |
| `GET /api/health` | Signaler que le service répond. | Public, `@PermitAll`. | Aucun. | `200` `{service: "secureproof-api", status: "UP", timestamp: string}`. | **Implémenté** comme contrôle de présence du service. Le bilan base, stockage et moteur demandé par SEC-RES-05 est absent. |
| `POST /api/documents` | Contrôler l’en-tête et la taille, calculer l’empreinte, enregistrer les métadonnées. | Bearer `SUBMITTER` ou `ADMIN`. | Paramètre `filename` facultatif, valeur par défaut `document.pdf`. Corps binaire brut `application/octet-stream`. | `201` `DocumentDto`. | `400` pour un contrôle PDF négatif, `500` possible si traitement en échec. **Partiel** pour l’import de production. |
| `GET /api/documents` | Retourner les documents du principal courant. | Bearer `SUBMITTER` ou `ADMIN`. | Aucun filtre, tri, curseur ou pagination déclarés. | `200` `DocumentDto[]`, vide si aucun document. Ordre non garanti. | **Implémenté** sur le stockage courant. Même périmètre personnel pour l’admin. |
| `GET /api/documents/{id}` | Lire les métadonnées. | Bearer `SUBMITTER`, `VERIFIER` ou `ADMIN`. Propriétaire ou admin. | `id` de chemin, reçu comme chaîne. Identifiant généré au format UUID. Aucun corps. | `200` `DocumentDto`. | `404` absent, `403` explicite si appartenance refusée. **Implémenté** pour le détail courant, réponse uniforme SEC-AUTHZ-03 à réaliser. |
| `GET /api/documents/{id}/verify` | Consulter l’empreinte déjà enregistrée et journaliser la consultation. | Bearer `SUBMITTER`, `VERIFIER` ou `ADMIN`. Aucun contrôle d’appartenance dans la méthode. | `id` de chemin. Aucun corps ni fichier soumis. | `200` `DocumentDto & {integrityStatus: "REGISTERED"}`. | `404` absent. **Partiel** pour EF-08 à EF-10. Activation utilisateur suspendue jusqu’à validation de la politique d’accès. |
| `DELETE /api/documents/{id}` | Supprimer l’enregistrement de métadonnées. | Bearer `ADMIN`. | `id` de chemin, aucun corps. | `204`, corps vide. | `404` absent. **Implémenté** pour la suppression en mémoire, prévue comme action de démonstration après validation du déploiement. |

- `TokenResponse` contient `{token: string}`. `DocumentDto` contient `{id: string, filename: string, sha256: string, sizeBytes: number, uploadedAt: string}`. `sha256` est une chaîne hexadécimale de 64 caractères. `uploadedAt` et le `timestamp` de santé sont sérialisés depuis des `Instant`. `ownerId` appartient au modèle interne.
- `GlobalExceptionMapper` vise `application/problem+json` avec `{type, title, status, detail, instance}`. Il transforme les exceptions non HTTP en 500 générique et borne le texte des exceptions HTTP. La forme des refus d’authentification et d’autorisation dépend aussi du runtime. Le client accepte des réponses sans corps, HTML ou JSON malformé sur erreur, et traite un HTML en 2xx sur une requête JSON comme une erreur de protocole. Un `204` reste un succès sans données.
- Le code utilise des identifiants UUID sous forme de chaînes pour les documents et les comptes. Le validateur PDF accepte strictement plus de 5 octets jusqu’à 20 971 520 octets. L’API consomme un `byte[]` entier et ne publie ni identifiant de tâche, ni progression de traitement, ni clé d’idempotence. Le client encode `filename` en paramètre de requête et `id` en segment de chemin.

Sources par ressource · [AuthResource](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/resource/AuthResource.java) · [DTO IAM](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/resource/dto/) · [HealthResource](../backend/secureproof-api/src/main/java/tn/supcom/secureproof/api/HealthResource.java) · [DocumentResource](../backend/secureproof-api/src/main/java/tn/supcom/secureproof/api/resource/DocumentResource.java) · [DocumentRecord](../backend/secureproof-api/src/main/java/tn/supcom/secureproof/api/store/DocumentRecord.java) · [PdfMagicBytesValidator](../backend/secureproof-pdf-engine/src/main/java/tn/supcom/secureproof/engine/PdfMagicBytesValidator.java) · [GlobalExceptionMapper](../backend/secureproof-api/src/main/java/tn/supcom/secureproof/api/error/GlobalExceptionMapper.java)

## 5. Exigences de sécurité et responsabilités

La figure 4.1 situe le navigateur à la frontière FC-01, devant le frontal HTTPS et l’API qui applique rôle et autorisation par objet. FC-02 isole la file et le processus PDF. FC-03 à FC-06 couvrent la base, le stockage privé, l’audit et les secrets. FC-07 couvre la gestion WildFly et FC-08 les copies déjà téléchargées. Le cahier conceptuel priorise trois risques critiques conditionnels dans son modèle STRIDE/OWASP · perte des marqueurs T-02, accès documentaire non autorisé I-01 et épuisement mémoire D-01. La validation liée à ces trois risques dépend de résultats serveur et d’essais contrôlés. [Cahier conceptuel §§2–4, figure 4.1](../docs/cahier_conceptuel.pdf)

| Références | Cible et contribution frontend | État à la lecture du code |
| --- | --- | --- |
| SEC-AUTH-01 à SEC-AUTH-04 | Identité individuelle, Argon2id cible 65 536 KiB / 3 / 1, verrouillage de 15 min après 5 échecs en 15 min, mot de passe d’au moins 12 caractères et contrôle des mots de passe courants. Formulaires accessibles, login à message uniforme et traitement du refus ou du délai serveur. | UUID utilisateur, Argon2id à 12 288 KiB / 3 / 1, sel et sortie de 32 octets, comparaison en temps constant et calcul factice pour compte inconnu. Pas de validation métier du format/du mot de passe ni de verrouillage. Le test puis l’insertion dans le store sont des opérations distinctes. Le compte admin de développement est créé au démarrage sans garde d’environnement. |
| SEC-AUTH-05 à SEC-AUTH-08, SEC-WEB-01/04 | Inactivité 15 min, plafond 8 h, rotation à la connexion, cookie `HttpOnly; Secure; SameSite=Strict`, CSRF synchronisé sur mutations et validation d’Origin côté serveur. Réauthentification de moins de 5 min pour administration/révocation (S), TOTP admin/analyste (C). Garder jetons et fichiers hors du stockage Web. | Jeton PASETO signé Ed25519, PAE et TTL fixe de 3 600 s. Clé éphémère au démarrage. Route d’authentification et filtre Bearer présents. Session cookie, CSRF, gestion de l’inactivité, révocation, renouvellement, réauthentification et TOTP absents. |
| SEC-AUTHZ-01 à SEC-AUTHZ-06 | Quatre rôles, refus par défaut, vérification d’appartenance, UUID et 404 uniforme, privilèges DB minimaux, accès analyse réservé à l’analyste et l’admin, révocation effective à la prochaine requête. Route et menu dérivés des permissions pour l’ergonomie. Le contrôle serveur reste déterminant. | Trois rôles. Annotations et filtre présents, mais aucun test HTTP du branchement à l’autorisation dans WildFly. `getById` applique le garde avec 403. `verify` renvoie les métadonnées sans le garde. Persistance, accès par copie et révocation absents. |
| SEC-INT-01 à SEC-INT-05, SEC-NR-01 à SEC-NR-03 | Références immuables et associations HMAC, quatre verdicts d’intégrité, identité sur les opérations, rapports horodatés et hashés, règles de confiance explicites. Afficher uniquement les états et indices autorisés déclarés par l’API. | UUID et SHA-256 d’import, consultation `REGISTERED` et audit partiel. HMAC d’associations, rapports et verdicts absents. |
| SEC-DATA-01 à SEC-DATA-06, SEC-ARCH-01 | HTTPS, HSTS, stockage privé, chiffrement au repos (S), secrets hors dépôt, rotation/versionnement des clés et absence de données sensibles dans les marqueurs, erreurs et journaux. Aucune URL publique directe pour les copies. Interface WildFly filtrée et dédiée. | Les scripts définissent des règles HSTS et redirection HTTP. Le réglage TLS et le binding de la console ne sont pas établis par ces fichiers. Pas de stockage PDF, et les clés PASETO/audit changent au démarrage. Le secret d’amorçage admin dans la source bloque la production. |
| SEC-DOC-01 à SEC-DOC-09 | Limites 20 Mo et 200 pages, vérification de signature et structure, rejet du contenu actif, limites de processus de 30 s, 512 Mio de heap et 768 Mio de mémoire totale comme cibles initiales. Mêmes contrôles en investigation, gestion sûre des noms, moteur isolé, résultats expérimentaux de robustesse. Le navigateur contrôle la taille et éventuellement les cinq octets initiaux pour informer rapidement. | Le plafond serveur de l’import est 20 Mio. Les contrôles paginaires, structurels et de contenu, le traitement isolé et les évaluations restent à réaliser. Le seuil exact en octets pour la cible 20 Mo doit être rendu explicite dans le contrat. |
| SEC-AUD-01 à SEC-AUD-06 | Acteur, action, ressource, résultat, date UTC, IP et identifiant de requête. Journal en ajout seul, vérification toutes les 24 h, alertes pour refus répétés ou HMAC invalide, conservation 12 mois et ancrage quotidien indépendant. UI de lecture filtrée réservée à l’administrateur. | Chaînage HMAC-SHA256 et vérification manuelle en mémoire. Neutralisation CRLF et masquage de motifs sensibles dans le détail. L’identité, l’IP, la référence de ressource et la corrélation ne sont pas uniformément auditées. Aucun appel d’authentification ou de refus d’accès ni rétention, ancrage, alerte ou API de lecture en source. |
| SEC-WEB-02/03 et SEC-WEB-05 à SEC-WEB-08 | CSP sans `unsafe-inline`, `frame-ancestors`, `nosniff`, rendu React échappé, Jakarta Validation et requêtes paramétrées côté serveur, analyse de dépendances en CI, service worker statique et `Cache-Control: no-store` côté API sur les réponses sensibles. | Base Workbox et `nosniff` sur le host statique. Le README annonce CSP et X-Frame-Options. Les CLI fournis définissent `private,no-cache` sur le frontend et `nosniff` sur le host statique. CSP, anti-framing et `no-store` restent à confirmer. La CI analyse les secrets. Le scan de dépendances reste à intégrer. |
| SEC-RES-01 à SEC-RES-06 | 100 requêtes/min/IP, 5 imports/min/utilisateur, 2 traitements simultanés et 20 en attente, sauvegarde quotidienne avec restauration testée, RPO ≤ 24 h, RTO ≤ 4 h, santé des dépendances, p95 < 2 s hors PDF et erreurs serveur < 1 % sous charge de référence. Le client expose proprement 429/503 et applique une reprise explicite. | Limite applicative de taille et santé statique. Débit, file, sauvegarde, reprise et mesures de production restent à établir. |

Le recueil §9 définit les IDs et les cibles. Les rôles à la conception sont distincts des annotations présentes dans le code. Les notes de la figure 4.1 et les mentions du README sur les contrôles déployés ne constituent pas des preuves de configuration active. `InMemoryIdentityStore` figure dans la révision `707ce90`. [Recueil §§9–11](../docs/recueil_des_besoins.pdf) · [Argon2idHasher](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/crypto/Argon2idHasher.java) · [ChainedAuditService](../backend/secureproof-audit/src/main/java/tn/supcom/secureproof/audit/ChainedAuditService.java) · [EndpointSecurityArchitectureTest](../backend/secureproof-api/src/test/java/tn/supcom/secureproof/api/EndpointSecurityArchitectureTest.java) · [CLI Undertow](../deploy/default-host.cli)

## 6. Interfaces et parcours

Ces chemins sont des routes SPA proposées. Les capacités bloquées peuvent être représentées dans les vues de conception avec un état « Service indisponible » et une explication courte. Leur accès et leurs actions en environnement intégré dépendent des contrats et autorisations vérifiés. Les démonstrations de présentation utilisent des exemples synthétiques explicitement signalés et isolés du build intégré.

| Route proposée | Public | Parcours et décision d’activation |
| --- | --- | --- |
| `/`, `/connexion` | Tous | Accueil redirigé selon état de session. Formulaire email/mot de passe, remise en focus des erreurs, redirection interne autorisée après connexion, traitement du délai et de l’indisponibilité. |
| `/inscription` | Visiteur en démonstration | Confirmer les champs et créer un `SUBMITTER`. Passage direct en session après réception du jeton. L’administration de comptes constitue le parcours cible. |
| `/tableau-de-bord` | Chaque rôle | Accueil avec son activité et ses actions accessibles. En mode actuel, afficher uniquement un comptage issu de la liste personnelle de l’émetteur/admin et les actions réellement disponibles. |
| `/documents`, `/documents/importer` | Émetteur, admin en mode actuel | Consulter la liste personnelle, filtrer par nom et trier localement. Sélectionner un PDF, contrôler son admissibilité, transférer et ouvrir sa fiche sur 201. La progression éventuelle décrit l’envoi. |
| `/documents/:id` | Émetteur propriétaire. Accès admin prévu par le code actuel. | Nom, date, taille, UUID et empreinte d’origine. Copier l’empreinte sur action explicite. Afficher un état de ressource indisponible sur refus ou absence. Suppression uniquement pour l’admin en environnement de démonstration validé, avec confirmation et mise à jour après 204. |
| `/documents/:id/protection` | Émetteur propriétaire | Suivre les états serveur de la protection et consulter les références originales et protégées. Montrer la méthode utilisée si le serveur l’expose. Bloqué par le moteur, le stockage et le contrat de traitement. |
| `/verification` | Émetteur et, dans l’investigation, analyste/admin selon contrat | Soumettre un PDF et consulter le verdict d’intégrité et la référence autorisée. Bloqué par l’API de vérification réelle. Une consultation limitée de référence pourrait être affichée sur la fiche après correction et vérification de ses droits. |
| `/distributions`, `/distributions/nouvelle`, `/distributions/:id` | Émetteur sur son périmètre | Choisir un document et des destinataires autorisés, confirmer, suivre les copies générées, consulter l’historique et révoquer l’accès futur. Bloqué par l’annuaire et les contrats de distribution. |
| `/copies`, `/copies/:id` | Destinataire attribué | Consulter et télécharger sa copie via un endpoint authentifié. Retirer l’accès de l’interface lorsque le serveur indique révocation ou retrait. Bloqué par rôle, stockage et API. |
| `/investigations`, `/investigations/nouvelle`, `/investigations/:id` | Analyste, admin selon périmètre serveur | Soumettre, suivre, consulter verdict d’intégrité puis confiance d’attribution, horodatage, indices autorisés et limites. Télécharger le rapport serveur si disponible. Bloqué par le moteur et les contrats d’analyse. |
| `/administration/utilisateurs`, `/administration/utilisateurs/:id` | Admin | Liste, création, édition, attribution de rôle et désactivation avec confirmation et réauthentification selon contrat. Bloqué par l’API de comptes. |
| `/administration/audit` | Admin | Liste filtrable par action, acteur, résultat et date UTC selon les champs exposés. Détail ou pagination selon contrat, résultats en lecture seule. Bloqué par l’API d’audit. |
| `/acces-refuse`, route de repli, écran hors connexion | Tous | Retour vers la navigation autorisée. Déconnexion dans le menu de compte, expiration annoncée et reprise de session via connexion. Shell hors connexion avec état utile et option de réessai. |

Les PDF fournissent les acteurs et les parcours de référence. La langue de l’interface sera le français, cohérent avec leurs libellés et le `lang="fr"` existant. Dates et tailles seront formatées avec `Intl` et des libellés français, avec indication UTC pour l’audit. Les formulaires et vues distinguent chargement initial, soumission, résultat vide, filtre sans résultat, accès indisponible, erreur récupérable et absence de connexion. [Cahier des charges §§2 et 3.2](../docs/cahier_des_charges.pdf) · [Cahier conceptuel §4.5](../docs/cahier_conceptuel.pdf) · [HTML](index.html)

## 7. Architecture frontend

La structure suit les modules du cahier des charges §3.2 et le squelette actuel. Un dossier intervient lorsque sa responsabilité est utilisée. Les types DTO éloignent les détails de transport des vues et facilitent une migration de session ou de rôle. [Cahier des charges §3.2](../docs/cahier_des_charges.pdf) · [Dépendances](package.json) · [TypeScript](tsconfig.json)

```text
frontend/
  public/
    icons/                  Icônes du manifeste et de l’application
  src/
    main.tsx                Entrée Vite
    App.tsx                 Composition de l’application
    app/
      router.tsx            Routes, gardes et navigation par rôle
      layouts/              Connexion et espace authentifié
    components/
      ui/                   Bouton, champ, carte, badge, dialogue
      feedback/             Chargement, erreur, état vide, hors ligne
    features/
      authentication/
      dashboard/
      documents/
      protection/
      verification/
      distributions/
      investigation/
      audit/
      administration/
    services/
      apiClient.ts          Axios, configuration, erreurs et authentification
      authApi.ts            Login et inscription du contrat actuel
      documentsApi.ts       Opérations documentaires déclarées
      healthApi.ts          Santé du service
    store/
      authStore.ts          Session non persistée et cycle de vie
    types/
      api.ts                DTO de transport partagés
    utils/
      format.ts             Formatage français
    styles/
      tokens.css
      globals.css
  tests/                    Scénarios navigateur et traçabilité EF/SEC
  vite.config.ts
  IMPLEMENTATION_PLAN.md
```

**Composition et état.** Conserver React Router pour la navigation et définir les droits des vues dans une source utilisée par le menu et les gardes. Utiliser un layout public de connexion et un layout applicatif avec barre supérieure, navigation responsive et zone principale. Le garde de session précède le garde de rôle. Les liens profonds passent les mêmes gardes que le menu. Regrouper pages, composants locaux et hooks d’accès propres à un métier dans sa fonctionnalité. Conserver formulaire, filtres, modales, fichiers et résultats de requête au niveau de la vue. Réserver Zustand à la session et à son état d’initialisation. Le tableau de bord dérive ses indicateurs disponibles des réponses autorisées.

**Contrats et requêtes.** Centraliser Axios avec une base de confiance explicitement configurée. Les modules métier prennent des paramètres typés et exposent des données ou des erreurs normalisées. Valider à l’exécution les réponses minimales nécessaires avant d’afficher un succès, en particulier les réponses de session, de document et les éventuels verdicts. Utiliser un signal d’annulation quand une vue disparaît ou que la session change, et ignorer les réponses d’une ancienne session. Encoder les paramètres via Axios et les identifiants dynamiques par segment. Envoyer le fichier lui-même sous `application/octet-stream` sur l’import actuel. Garder les données dans la vue et invalider liste et détail après une mutation confirmée. Un transfert interrompu peut avoir été reçu par le serveur. Proposer de recharger la liste avant une nouvelle soumission et bloquer les doubles soumissions. Les téléchargements futurs utilisent la réponse autorisée et libèrent immédiatement toute URL d’objet après usage.

**Session de démonstration.** Utiliser un état `initialisation`, `anonyme` ou `authentifié`, avec le jeton Bearer en mémoire uniquement. Sur une réponse d’authentification valide, lire les claims documentés de `TokenClaims` pour la navigation et l’expiration. Le format courant est `v4.public.` suivi d’un bloc base64url contenant la charge UTF-8 et une signature de 64 octets. Vérifier le format, les types, le rôle connu, l’identité et l’expiration avant d’utiliser les claims. La lecture locale sert à l’UX et le serveur vérifie le jeton, le rôle et l’objet. Expirer la session selon `exp`, avec un contrôle à la reprise de l’onglet et avant les requêtes. Un 401 protégé vide session et données, annule les appels et redirige vers la connexion. Un 401 de login reste une erreur du formulaire. Un 403 journalisé côté serveur, si disponible, reste un refus pour le client et conserve la session valide. Le rechargement et la fermeture de l’onglet perdent la session. La déconnexion locale efface l’état et ne révoque pas le jeton côté serveur. Ce mode est limité à une instance de démonstration validée. [TokenClaims](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/paseto/TokenClaims.java) · [PasetoV4Public](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/paseto/PasetoV4Public.java) · [PasetoSecurityContext](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/filter/PasetoSecurityContext.java)

**Session cible.** Réutiliser la même interface d’état et adapter le transport dès que l’équipe backend fournit le contrat cookie. Charger le contexte de session depuis un mécanisme authentifié documenté, lire le rôle fourni, traiter l’expiration côté serveur, fournir le jeton CSRF selon le contrat et appeler l’invalidation serveur à la déconnexion. Les mutations attendent l’initialisation complète, y compris la disponibilité du jeton CSRF. Le navigateur utilise les attributs de cookie émis par le serveur. Préférer un frontal HTTPS de même origine servant l’API sous `/api` si l’exploitation le fournit. Le déploiement sur les hôtes séparés nécessite une configuration CORS compatible avec les cookies et la validation d’Origin documentée. Aucun endpoint de session supplémentaire n’est présumé. [Recueil SEC-AUTH-05 à SEC-AUTH-08, SEC-WEB-01/04](../docs/recueil_des_besoins.pdf) · [Cahier conceptuel §4.4.1](../docs/cahier_conceptuel.pdf)

**Erreurs et confidentialité.** Traduire les erreurs par statut et type stable. Traiter 400/413/415 sur l’import, 409 sur l’inscription, 401/403/404 selon le contexte, 429 et 503 avec réessai explicite et `Retry-After` s’il est disponible, les autres 5xx, les délais, les réponses inattendues et la perte réseau. Utiliser un message commun pour les fiches interdites ou absentes. Échapper toutes les données via React, dont noms de fichiers et valeurs d’audit. Écarter des journaux et de la télémétrie les en-têtes d’autorisation, données d’identité, fichiers et corps sensibles. Les secrets restent côté serveur. Garder le filtre de liste local et les noms, hashes, fichiers et données de session hors de la persistance navigateur. La SPA refuse les redirections de retour vers des URL externes et n’intègre pas de PDF non fiable dans un aperçu actif. Les contrôles du navigateur aident à la saisie et les vérifications de contenu restent côté serveur.

**PWA.** Compléter le manifeste français, la couleur de thème, `start_url`, `scope` et les icônes locales 192 et 512 px, dont une icône maskable adaptée. Garder Vite PWA/Workbox et précacher une liste contrôlée de fichiers publics du shell et d’assets à noms versionnés. Exclure les chemins API et les téléchargements du cache et du repli de navigation, sur l’origine de la SPA et sur l’origine API configurée. Couvrir `/api` et `/api/`, les variantes exactes de configuration et toute route sensible future. Une réponse API reste réseau uniquement, sans réponse hors ligne synthétique de succès. Hors connexion, afficher le shell et un état de déconnexion réseau, sans liste documentaire, PDF, file locale, synchronisation d’arrière-plan ni replay de mutation. Purger d’éventuels caches privés obsolètes lors de la mise à jour. Informer de la nouvelle version et attendre la fin d’un transfert avant le rechargement du shell. Le serveur applique `Cache-Control: no-store` pour le contenu sensible. [Vite](vite.config.ts) · [Recueil SEC-WEB-06/08](../docs/recueil_des_besoins.pdf)

**Choix de dépendances.** La phase 2 conserve React 18, TypeScript strict, Vite, React Router, Zustand, Axios et Vite PWA. Elle adopte Tailwind CSS avec le plugin Vite officiel pour suivre le cahier des charges et conserve des variables CSS partagées pour les tokens. Lucide fournit l’iconographie. Le fichier de verrouillage npm couvre les dépendances et le build lance la vérification TypeScript. [Cahier des charges §3.2](../docs/cahier_des_charges.pdf) · [package.json](package.json) · [Installation Tailwind avec Vite](https://tailwindcss.com/docs)

## 8. Spécification visuelle

La référence Assini fournie inspire la densité du tableau, la compacité de la barre latérale, les surfaces blanches et l’accent sarcelle. SecureProof adopte une navigation centrée sur ses tâches, un en-tête de page sobre et une colonne de travail qui utilise toute la largeur disponible. La liste des documents est l’élément principal de l’espace émetteur.

| Élément | Choix proposé |
| --- | --- |
| Fond et surfaces | Fond `#F5F7FA`, cartes et tableaux `#FFFFFF`, séparateurs `#E2E8F0`. Bordure à 1 px, rayon 10–12 px, ombre légère réservée aux surfaces flottantes. |
| Texte et actions | Texte `#0F172A`, secondaire `#475569`. Bouton principal `#0F766E` avec texte blanc, survol `#115E59`, focus à bord visible. Navigation active avec fond sarcelle clair, texte et icône foncés. |
| États | Positif `#047857` sur `#ECFDF5`, attention `#92400E` sur `#FFFBEB`, erreur `#B91C1C` sur `#FEF2F2`. Associer un libellé à chaque icône et couleur. « Empreinte enregistrée » emploie un style informationnel neutre. |
| Typographie | Pile système de type `system-ui`, texte 14–16 px, titres 24–28 px sur desktop, 22–24 px sur mobile. Chiffres tabulaires pour les colonnes de taille, monospace pour UUID et empreintes. |
| Grille et navigation | Sidebar de 216 px, barre haute de 56 px, marges de 24–32 px sur grand écran. Échelle d’espacement 4/8/12/16/24/32 px. Sur mobile, commande nommée pour ouvrir le menu, fermeture au clavier et focus restauré. Marges de 16 px. |
| Tableau documentaire | Colonnes initiales « Nom », « Importé le », « Taille », « Actions ». Le SHA-256 complet figure dans la fiche. Recherche dans la liste personnelle, tri contrôlable au clavier et actions à libellés précis. Sur mobile, mêmes informations sous forme de lignes empilées avec nom et actions visibles. |
| Cartes et formulaires | Indicateurs compacts issus de données autorisées, champs avec label persistant, détail des opérations sensibles à la confirmation. Zone de fichier accessible au clavier par un champ natif. Les éléments de chargement suivent la taille de la surface attendue. |

Les couples de couleurs de texte retenus ici dépassent 4,5:1 selon le calcul des contrastes. Les interactions finales devront conserver ce niveau sur tous les états de texte, offrir des cibles confortables, un ordre de tabulation logique, des noms accessibles, un focus visible et des annonces `aria-live` pertinentes. Prévoir un lien d’évitement, des entêtes de tableau, le focus du premier champ invalide et le retour du focus après les dialogues. Tester la largeur de 320 px, le zoom à 200 % et la préférence de mouvement réduit. Utiliser des illustrations et des animations uniquement si elles facilitent une tâche de l’utilisateur.

## 9. Dépendances bloquantes et intégration WildFly

| Priorité | Dépendance | Conséquence et condition de levée |
| --- | --- | --- |
| Bloquant intégration | Routage du WAR, découverte CDI/JAX-RS, sérialisation JSON, implémentation effective des annotations de rôles avec le filtre PASETO. | Vérifier sur l’instance de test les opérations publiques et protégées, l’identité réelle, les droits par rôle, le refus pour les jetons absents ou invalides et la portée d’un accès autorisé. Une annotation en source ne valide pas le runtime. |
| Bloquant intégration | L’URL d’API réelle reste à établir pour les hôtes configurés. | Le proxy Vite de développement doit atteindre le host et contexte du WAR. Le build WildFly doit viser un frontal de même origine confirmé ou une origine API explicite. Vérifier les prérequêtes d’upload et suppression, le type MIME des réponses et les codes de statut. |
| Bloquant sécurité | Politique d’objet sur `verify` et refus uniformes, compte admin d’amorçage dans le code. | Garder la consultation par identifiant désactivée côté UI. Déployer uniquement sur une instance de test isolée avec données synthétiques jusqu’à correction et validation serveur. Bloquer la mise en production tant que la source d’identifiants d’amorçage reste active par défaut. |
| Bloquant production | Cookie de session, identification courante, déconnexion/révocation, CSRF, rôles cibles et validation/limitation de l’authentification. | L’API doit publier les règles de cycle de vie, les moyens d’obtenir le rôle vérifiable, les attributs de cookie, les erreurs et les autorisations applicables. Passage du client au contrat cookie après validation de bout en bout. |
| Bloquant métier | Persistance des comptes et des métadonnées, stockage privé des octets, moteur PDF isolé, associations authentifiées et contrat de tâche. | Les comptes et références actuels disparaissent au redémarrage. Il faut le stockage des versions, l’isolation, la protection et l’extraction, un contrat de statut de traitement et les quatre verdicts d’intégrité réels. |
| Bloquant métier | Adressage des destinataires, copies, historique, téléchargements et révocation, investigation et export, administration et audit. | Obtenir les contrats REST et leurs périmètres de rôle et d’objet avant intégration. Les noms d’endpoints, formats, filtres, pagination et états restent à définir par l’équipe backend. |
| Bloquant production | TLS/HSTS effectifs, CSP et anti-framing, en-têtes de confidentialité, CORS, audit durable, observabilité et résilience. | Vérifier CSP et `nosniff`, `no-store` sur auth et réponses sensibles, séparation de la gestion, protections et critères des §§5 et 10. Le frontend peut s’y conformer à partir des réponses effectivement déployées. |
| Bloquant build de déploiement | `deploy.sh` exige `npm ci` et le dépôt n’a pas de lockfile. | Produire et vérifier `frontend/package-lock.json` avec le Node 22 de la CI en phase 2. Le script peut alors consommer le build reproductible. |
| Bloquant déploiement du WAR | Le build Maven produit `secureproof-api.war`, le CLI référence `secureproof-api-1.0.war` et le script ne contient pas de commande de déploiement du WAR. | Faire confirmer par l’exploitation le nom du module livré, le déploiement de l’artefact et sa liaison au host API. `jboss-web.xml` déclare `/api` et le CLI définit un module web par défaut. Le chemin réellement servi doit être confirmé. |

Les propriétés `dev` ciblent `www.secureproof.local` et `api.secureproof.local`, les propriétés `prod` ciblent `www.secureproof.tn` et `api.secureproof.tn`. Les répertoires statiques sont respectivement `/home/secureproof/frontends/frontoffice` et `/var/opt/wildfly/www/root`. Construire les assets avec la base racine Vite pour cette publication. Le client de production utilise une base publique au build, proposée sous `VITE_API_BASE_URL`, avec validation de l’origine et des chemins. Le proxy de Vite règle uniquement le développement. Le script de déploiement vide le répertoire statique cible avant copie. Les phases de frontend produisent et valident `dist/` localement. L’application des scripts en environnement partagé relève de l’exploitation.

L’Undertow du host statique sert `index.html` en repli sur 404. Vérifier l’ouverture directe des routes SPA, le code HTTP résultant, le MIME et l’accès à `sw.js`, au manifeste et aux assets. Le repli doit préserver les erreurs des ressources et de l’API telles qu’observées par le navigateur. En hôtes séparés, le CLI déclare CORS avec `Access-Control-Allow-Origin: *` et credentials. Un futur envoi de cookies entre origines requiert une origine explicite et autorisée. Valider le routage HTTPS, les réponses aux prérequêtes avec `Authorization` ou CSRF et les en-têtes visibles. L’absence de déclaration CSP et TLS dans les scripts fournis laisse ces propriétés à contrôler sur l’instance. [deploy.sh](../deploy/deploy.sh) · [default-host.cli](../deploy/default-host.cli) · [add-host.cli](../deploy/add-host.cli) · [add-api.cli](../deploy/add-api.cli) · [API dev](../deploy/api-dev.properties) · [API prod](../deploy/api-prod.properties) · [Host dev](../deploy/default-host-dev.properties) · [Host prod](../deploy/default-host-prod.properties) · [POM WAR](../backend/secureproof-api/pom.xml)

## 10. Feuille de route et vérification

### Phase 2 · Système visuel, navigation et interfaces

1. Verrouiller les dépendances frontend, établir les tokens, les contrôles accessibles et les layouts public et applicatif.
2. Mettre en place les routes françaises et leur politique de navigation. Livrer en premier la connexion, l’accueil émetteur, la liste, l’import et le détail. Concevoir ensuite les vues de protection, vérification, distributions, copies, investigation, comptes et audit identifiées au §6.
3. Représenter les parcours dépendants du serveur par des états d’indisponibilité dans le build intégré. Les vues développées sur exemples restent isolées et identifiées comme telles.
4. Vérifier `npm ci` et le build. Exercer les routes, le clavier, le petit écran, les messages de validation et les états sans données. Le lot est prêt lorsque chaque parcours documenté a une vue cohérente et que les actions actives correspondent au périmètre de la phase.

### Phase 3 · API, authentification et autorisation

1. Confirmer la base API depuis Vite et depuis le host WildFly. Relever les réponses réelles de santé, login et erreurs. Valider l’autorisation effective avec des comptes synthétiques avant de brancher les opérations documentaires.
2. Brancher le client Axios typé, le cycle de session Bearer en mémoire et les sources de navigation. Exercer login, inscription de démonstration, expiration, rechargement, refus de rôle et isolement entre comptes.
3. Brancher upload brut, liste personnelle et détail. Vérifier les réponses 201/200 et les états d’erreur. Tester la suppression admin et le 204 sur données synthétiques après validation de l’autorisation. Documenter le contrat `REGISTERED` et conditionner son affichage à la validation de la politique d’objet.
4. Activer les capacités métier au fur et à mesure de la réception des contrats vérifiés. Valider en priorité le périmètre d’objet et l’exactitude du rendu. Le lot se termine avec un bilan des opérations testées et des capacités encore dépendantes de l’API.

### Phase 4 · Sécurité et PWA

1. Livrer les mesures frontend de la carte SEC du §5. Tester l’échappement, les redirections, les erreurs françaises et l’effacement de session. Intégrer le contrat cookie, CSRF et déconnexion serveur à sa disponibilité et vérifier SEC-AUTH-05/06 et SEC-WEB-01/04 dans le navigateur.
2. Finaliser manifeste, icônes, scope, cache public, mise à jour et écran hors connexion. Tester navigation en ligne/hors ligne après import et après déconnexion, changement de session, mise à jour du worker et inspection de Cache Storage. Les requêtes sensibles échouent proprement hors réseau.
3. Vérifier les en-têtes HTTP réels, l’installation sur un navigateur compatible et les frontières d’origine. Les capacités nécessitant un contrôle serveur restent bloquées lorsque ce contrôle demeure absent ou non vérifié.

### Phase 5 · Tests, débogage et préparation WildFly

1. Exécuter à nouveau le build propre sous Node 22, contrôler le bundle et les routes publiques/protégées. Capturer les écarts reproductibles et corriger les causes relevant de `frontend/`.
2. Effectuer les scénarios de la matrice ci-dessous sur l’environnement intégré, avec comptes synthétiques et PDF inoffensifs. Valider SPA, assets, service worker, chemins/API, CORS et en-têtes sur le host réellement servi. Pour tout écart serveur, consigner l’exigence, l’attendu et le résultat observé sans données sensibles.
3. Fournir `dist/` versionné par le build, les résultats de validation et la liste de blocages résiduels. La démonstration intégrée est prête lorsque les parcours validés fonctionnent sur WildFly. La mise en production requiert la satisfaction des exigences Must applicables et la levée des blocages de sécurité, de métier et de déploiement.

| Niveau | Vérifications prévues |
| --- | --- |
| Build et fonctions frontend | `npm ci`, TypeScript/Vite, contrôles de décodage/expiration, choix de route par rôle, validation des réponses, formatage, normalisation d’erreurs et contrôle de fichier. Commencer par des fonctions pures et un petit nombre de tests de régression ciblés. |
| Navigateurs et UX | Connexion valide et invalide, annulation, temps d’attente, liste vide et filtrée, import accepté et rejeté, double clic, perte réseau, fiche interdite, suppression confirmée sur compte de test, rechargement et logout. Tester clavier, lecture des messages, focus, tailles mobiles et bureau. |
| Contrat et autorisation | Comparer réponses et types observés aux huit opérations. Vérifier que les utilisateurs A et B conservent des périmètres distincts pour les fixtures qui leur sont attribuées, que les refus sont cohérents et que les mutations restent limitées à leur rôle. Tester cookie, CSRF, expiration et révocation lorsque le serveur les fournit. SEC-AUTH-03/05/06 et SEC-AUTHZ-01/02/03/05/06. |
| Confidentialité navigateur et PWA | Inspecter stockages Web, caches, service worker, téléchargements, en-têtes, repli SPA et effets du logout, du mode hors ligne et de la mise à jour. Vérifier l’échappement avec des valeurs de test inoffensives. SEC-WEB-01 à SEC-WEB-04, SEC-WEB-06/08. |
| Métier et exploitation | Importer des fichiers aux limites documentées. Vérifier les quatre verdicts réels, les trois niveaux d’attribution, l’accès à la copie attribuée, la révocation, l’historique et l’audit lorsque ces services existent. Les tests de robustesse du moteur et la preuve des limites de ressources reviennent à l’équipe backend et exploitation. EF-03, EF-06 à EF-19, EF-T1 à EF-T4, SEC-DOC, SEC-NR, SEC-AUD et SEC-RES. |

Le suivi associe à chaque résultat l’ID EF ou SEC, le scénario, l’environnement, la réponse attendue, la réponse observée et l’état « vérifié » ou « bloqué ». La suite de tests frontend actuelle ne fournit aucun runner. Commencer par les contrôles de build et les scénarios manuels reproductibles. Une automatisation navigateur ciblée des parcours critiques pourra être ajoutée dans `frontend/` si elle est nécessaire au suivi des régressions. Les tests d’architecture backend servent de preuve des annotations déclarées en complément des vérifications sur l’instance. [Recueil §§10–11](../docs/recueil_des_besoins.pdf) · [Cahier conceptuel §4.6](../docs/cahier_conceptuel.pdf) · [CI](../.github/workflows/ci.yml)

## 11. Avancement de la phase 2

Les interfaces françaises sont implémentées sur la branche locale `feature/frontend`. La composition emploie deux layouts, une politique commune aux routes et au menu et des composants de formulaire, tableau, dialogue, dépôt de fichier et retour d’état. Le thème emploie le sarcelle `#0F766E`, un fond gris clair, des surfaces blanches et l’emblème original SecureProof. [Routes](src/app/router.tsx) · [Politique](src/app/policy.ts) · [Tokens](src/styles/tokens.css) · [Composants](src/components/ui/)

| Espace | Navigation et routes disponibles en phase 2 |
| --- | --- |
| Public | `/`, `/connexion`, `/inscription`, `/session-expiree`, `/acces-refuse`, `/hors-ligne` et page introuvable. |
| Émetteur | Tableau de bord `/tableau-de-bord`. Mes documents `/documents`, import `/documents/importer`, fiche `/documents/:id`, protection `/documents/:id/protection`, vérification `/verification`, distributions `/distributions`, création `/distributions/nouvelle` et historique/détail `/distributions/:id` avec confirmation de révocation. |
| Destinataire | Tableau de bord, Mes copies `/copies` et fiche `/copies/:id`, état d’accès disponible ou révoqué et interface de téléchargement. |
| Analyste | Tableau de bord, Investigations `/investigations`, soumission `/investigations/nouvelle`, détail `/investigations/:id` et rapport `/investigations/:id/rapport`, avec verdict d’intégrité et confiance d’attribution distincts. |
| Admin | Tableau de bord, utilisateurs `/administration/utilisateurs`, création `/administration/utilisateurs/nouveau`, édition et désactivation `/administration/utilisateurs/:id`, journal `/administration/audit`, détail `/administration/audit/:id` et consultation des investigations. |
| Rôles actuels | Politique de compatibilité pour `SUBMITTER` (tableau de bord, import, liste et détail personnels) et `VERIFIER` (accueil informatif). Pour le contrat actuel, `ADMIN` peut aussi accéder aux vues de liste, d’import et de détail documentaires. |

### Aperçu et vérification

Depuis la racine du dépôt sous Windows, exécuter `npm.cmd --prefix frontend ci`, puis `npm.cmd --prefix frontend run dev -- --host 127.0.0.1 --port 5173 --strictPort`. Ouvrir [l’atelier local](http://127.0.0.1:5173/atelier.html). Le menu « Rôle de l’aperçu » de l’en-tête permet de sélectionner Émetteur, Destinataire, Analyste de sécurité ou Administrateur. L’atelier utilise son entrée et ses données synthétiques propres. Les changements de rôle et les formulaires d’aperçu ne contactent aucun service. La page de connexion de l’application intégrée est à [l’adresse locale principale](http://127.0.0.1:5173/).

L’installation par `npm ci`, la vérification `npm.cmd --prefix frontend run typecheck` et le build `npm.cmd --prefix frontend run build` ont réussi avec Node 24.18.0. Les tests Chrome couvrent les parcours publics et les quatre rôles, le tri, la pagination, les filtres et états vides, les contrôles PDF autour de 20 Mio, les confirmations, la navigation au clavier et les largeurs 320, 390, 768 et 1 440 px. Le contrôle de `dist/` confirme que le build contient uniquement l’entrée `index.html`, sans entrée d’atelier, identités synthétiques ni mécanisme de changement de rôle. En prévisualisation de production, une route protégée redirige vers la connexion et l’URL de l’atelier affiche la page introuvable de la SPA. Les tests n’ont observé aucun appel à l’API.

Les appels à l’API, la session réelle, les opérations documentaires, les téléchargements, l’audit et les mutations sont au périmètre des phases suivantes. Les interfaces indiquent la dépendance au service et les boutons d’exécution restent désactivés. `REGISTERED` correspond à l’empreinte enregistrée dans les métadonnées. Le plan de sécurité et la vérification effective sur WildFly restent suivis aux §§4, 5, 9 et 10.

**Trace d’attribution, phase 2.** Le demandeur a confirmé que l’implémentation complète assistée par IA était autorisée pour cette remise. ChatGPT (GPT-6) a généré les ajouts et modifications frontend de cette phase, dont le thème et le logo, les interfaces et composants, la navigation, les données synthétiques d’aperçu, les modifications de configuration et ce suivi. npm a généré le fichier de verrouillage. L’IA a également préparé et exécuté la vérification navigateur locale. Le périmètre de cette déclaration concerne les changements de la phase 2 et exclut le code préexistant et les spécifications élaborées par l’équipe. Les validations de l’équipe et les résultats WildFly restent à consigner par leurs auteurs. [Fiche d’attribution](../ATTRIBUTION.md#3-déclaration-de-lusage-des-intelligences-artificielles-ia)

## 12. Avancement de la phase 3

### Intégration et autorisation

La relecture du code à la révision `707ce90` confirme les huit opérations du §4. Cinq sont reliées aux interfaces. `GET /api/health` sert au diagnostic d’exploitation. La consultation `/verify` et la suppression restent désactivées. [AuthResource](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/resource/AuthResource.java) · [DocumentResource](../backend/secureproof-api/src/main/java/tn/supcom/secureproof/api/resource/DocumentResource.java) · [HealthResource](../backend/secureproof-api/src/main/java/tn/supcom/secureproof/api/HealthResource.java)

| Opérations intégrées | Contrat appliqué |
| --- | --- |
| `POST /api/auth/login`, `POST /api/auth/register` | `{email, password}` en JSON sans en-tête Bearer, puis validation du statut 200 ou 201 et du jeton. Inscription démo avec rôle `SUBMITTER`. |
| `GET /api/documents`, `GET /api/documents/{id}` | Jeton Bearer. Liste personnelle utilisée aussi pour le compteur du tableau de bord. Détail chargé directement depuis le serveur avec les métadonnées et l’empreinte SHA-256 de l’original. Les refus 403 et absences 404 donnent la même interface de fiche indisponible. |
| `POST /api/documents?filename=…` | PDF brut en `application/octet-stream`, nom encodé par Axios et validation locale de l’en-tête et de la limite de 20 Mio. Un seul envoi à la fois. Après un 201 validé, navigation vers le détail et nouvelle lecture de la liste au retour. Un résultat de transfert incertain oriente vers la liste avant toute nouvelle tentative. |

Zustand conserve uniquement en mémoire le jeton et les informations nécessaires à la session. Le décodage de la charge PASETO sert à l’affichage, à la navigation et au déclenchement de l’expiration. La signature et les droits restent à la charge du serveur. Un 401 protégé ou l’échéance de `exp` mettent fin à la session. Un 403 conserve la session. La déconnexion annule les requêtes en cours et décharge les vues privées. Les liens de retour sont contrôlés selon les routes internes et le rôle courant. La déconnexion est locale car le contrat actuel n’expose aucune révocation. [authStore](src/store/authStore.ts) · [authApi](src/services/authApi.ts) · [Client Axios](src/services/apiClient.ts) · [TokenClaims](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/paseto/TokenClaims.java)

| Rôle émis par le serveur | Accès frontend avec le contrat actuel |
| --- | --- |
| `SUBMITTER` | Libellé Émetteur. Après connexion, liste et import personnels, détail autorisé, tableau de bord et écran de vérification indisponible. |
| `ADMIN` | Tableau de bord, sa liste personnelle, import et accès au détail autorisé par le serveur. Les interfaces d’administration, d’audit et d’investigation restent visibles avec opérations indisponibles. |
| `VERIFIER` | Tableau de bord informatif et ouverture d’un lien vers une fiche si le serveur en autorise l’accès. Aucune liste ni fonction d’analyste. |

Les quatre rôles cibles restent disponibles dans l’atelier. Le serveur actuel délivre trois rôles. Le client réel refuse les autres rôles dans les réponses d’authentification. [Politique](src/app/policy.ts) · [Routage](src/app/router.tsx) · [UserRole](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/model/UserRole.java)

### Configuration et vérification

Depuis la racine sous Windows, lancer les commandes suivantes.

```powershell
npm.cmd --prefix frontend ci
npm.cmd --prefix frontend run dev -- --host 127.0.0.1 --port 5173 --strictPort
```

L’application intégrée est à [l’adresse de connexion](http://127.0.0.1:5173/connexion). L’aperçu indépendant reste à [l’adresse de l’atelier](http://127.0.0.1:5173/atelier.html). Le proxy de développement dirige `/api` vers `http://localhost:8080`. Le build peut utiliser `VITE_API_BASE_URL` avec `/api` pour le frontal de même origine ou avec l’adresse HTTPS du host WildFly configuré, `https://api.secureproof.local/api` ou `https://api.secureproof.tn/api`. Les adresses HTTP sur la boucle locale servent au développement. Les origines externes non autorisées, les URL contenant des identifiants et les redirections HTTP sont refusées. [Validation de l’URL](src/services/apiBase.ts) · [Configuration Vite](vite.config.ts)

Le client utilise des délais de 15 s pour les appels JSON et de 90 s pour l’import. Les réponses sensibles sont demandées avec `cache: no-store` et le transport actuel n’envoie pas de cookies. Le client traduit les codes HTTP et extrait les champs de classification des réponses `application/problem+json`. Les détails bruts du serveur ne sont pas affichés. L’envoi utilise un indicateur indéterminé par défaut. `VITE_API_STREAM_UPLOAD=true` permet les pourcentages lorsque le navigateur et le chemin réseau supportent les flux d’envoi Fetch sur HTTP/2 ou ultérieur. Ce chemin reste à valider avec le frontal HTTPS. [Transport](src/services/apiClient.ts) · [Erreurs](src/services/apiError.ts)

`npm ci`, le contrôle TypeScript et le build de production ont réussi avec Node 24.18.0. Le test `node frontend/tests/phase3.browser.mjs`, à lancer avec le serveur Vite actif, intercepte les réponses dans Chrome. Il couvre la connexion, l’inscription et le conflit, la session expirée, la déconnexion avec requête en attente, les trois rôles actuels, le retour interne, la liste et le détail, l’envoi binaire et son interruption réseau, les doubles soumissions, les erreurs HTTP/RFC 9457 et les réponses invalides. Le même parcours passe sur le build avec `npm.cmd --prefix frontend run preview -- --host 127.0.0.1 --port 4173 --strictPort` et `node frontend/tests/phase3.browser.mjs --production`. L’atelier a conservé ses quatre rôles sans appel API en développement. Le bundle de production exclut l’entrée atelier, les fixtures et les commandes d’authentification ou de changement de rôle de l’aperçu. Ces essais valident le client avec des réponses de test. [Test navigateur](tests/phase3.browser.mjs)

### Points à transmettre à l’équipe backend

| Attendu | Observation en phase 3 |
| --- | --- |
| Une instance locale isolée répond et permet de vérifier les annotations sur HTTP. | `GET http://localhost:8080/api/health` a échoué à la connexion. Le proxy Vite a renvoyé 500. Aucun test HTTP réel de connexion, d’import, d’isolement entre utilisateurs ou de suppression admin n’a pu être exécuté. |
| L’API contrôle le rôle et l’objet, et la vérification repose sur le PDF effectivement soumis. | `getById` applique `OwnershipGuard` avec refus 403 et absence 404. `verify` ne possède pas le contrôle d’appartenance et retourne une référence `REGISTERED` sans PDF soumis. L’interface ne l’appelle pas. L’activation de la suppression dépend d’une vérification d’autorisation sur un serveur isolé. |
| La session cible utilise les cookies sécurisés, la protection CSRF, l’expiration inactive et la révocation serveur. | Le contrat courant émet des jetons Bearer d’environ une heure. Le navigateur applique l’échéance locale. Les cookies, CSRF et révocation restent à livrer. |
| Le serveur conserve les versions PDF, calcule les résultats et publie les contrats métiers. | L’import enregistre uniquement métadonnées et empreinte originale en mémoire. Protection, watermark, fingerprint, distribution, copies/téléchargements, révocation, investigation, export, administration et audit restent dépendants du serveur. |
| Le déploiement démontre le routage, les autorisations, CORS et la confidentialité HTTP. | Le host API, le déploiement WildFly et `Cache-Control: no-store` côté réponse restent à valider sur une instance existante. |

Sources · [DocumentResource](../backend/secureproof-api/src/main/java/tn/supcom/secureproof/api/resource/DocumentResource.java) · [OwnershipGuard](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/guard/OwnershipGuard.java) · [PasetoV4Public](../backend/secureproof-iam/src/main/java/tn/supcom/secureproof/iam/paseto/PasetoV4Public.java) · [GlobalExceptionMapper](../backend/secureproof-api/src/main/java/tn/supcom/secureproof/api/error/GlobalExceptionMapper.java)

**Fichiers de la phase 3.** Ajout des services `apiBase`, `apiClient`, `apiError`, `authApi` et `documentsApi`, des types API, du hook `useDocuments`, du composant `ApiFailure` et du test navigateur. Mise à jour d’`App.tsx`, du store de session, du routage, de la politique, de l’en-tête, des écrans d’authentification, de documents et du tableau de bord, des composants de dépôt PDF, des types de document et des styles associés.

**Trace d’attribution, phase 3.** ChatGPT (GPT-6) a relu le contrat serveur, modifié le code frontend d’intégration, écrit et exécuté les vérifications avec Chrome, et mis à jour ce plan. Les réponses de test proviennent d’interceptions éphémères hors du bundle applicatif. Aucun test sur un WildFly réel ni aucune validation par l’équipe n’est déclaré. Les modifications de la phase restent dans `frontend/`. [Fiche d’attribution](../ATTRIBUTION.md#3-déclaration-de-lusage-des-intelligences-artificielles-ia)

## 13. Avancement de la phase 4

Les exigences SEC et les 24 exigences EF ont été relues contre le frontend, le recueil et le cahier conceptuel. La matrice indique l’état avant phase, le contrôle ajouté, la preuve de vérification et les responsabilités serveur ou infrastructure. [Matrice de traçabilité](SECURITY_TRACEABILITY.md)

### Durcissement du client

- La session Bearer demeure en mémoire. Le client expire au premier terme entre `exp`, huit heures depuis l’émission et quinze minutes sans activité utilisateur native. Les vérifications ont lieu au retour de visibilité, à la reprise de la page et avant et après chaque appel protégé. L’expiration et la déconnexion annulent les requêtes et effacent les vues privées. Une déconnexion explicite efface aussi la destination de retour.
- Le routage applique la politique existante après la mise à jour de React Router. L’aperçu change de rôle et de route dans la même transition. Les tests confirment l’effet distinct des statuts 401 et 403, le refus des retours externes et l’affichage littéral d’un nom contenant du balisage.
- La taille et le préfixe binaire PDF sont vérifiés à la sélection et avant l’envoi. L’envoi conserve le corps binaire brut, l’annulation et le retour à la liste en cas d’issue incertaine. Les feuilles de route et écrans séparent UUID d’enregistrement, UUID stéganographique, empreinte d’origine, empreinte protégée et empreinte finale. Le traitement de protection est présenté comme déclenché à l’import dans le parcours cible. L’historique de vérification est représenté avec son indisponibilité serveur. [Session](src/store/authStore.ts) · [Cycle de vie](src/app/useSessionLifecycle.ts) · [Validation PDF](src/utils/pdf.ts)

### PWA et cache

Le manifeste français déclare l’identifiant, le départ et le scope à la racine, le mode autonome, la couleur sarcelle et le fond de l’interface. Les icônes PNG 192 et 512 px reprennent l’emblème SecureProof. Une icône 512 px à fond plein est prévue pour le masque. Le bouton d’installation apparaît lorsque le navigateur fournit son invite.

Le worker de production met en précache la seule interface publique. La liste du build couvre `index.html`, le manifeste, les icônes, le logo et les fichiers JavaScript/CSS générés. Chaque téléchargement est de même origine, sans cookies ni suivi de redirection, et vérifié avec SHA-384 avant écriture. Une navigation en ligne utilise le réseau. En cas d’échec réseau, seules les routes SPA reconnues peuvent utiliser le shell statique. Les chemins `/api` et `/api/`, les origines API distinctes, les requêtes autorisées et les autres URLs ne sont jamais servies par ce cache. Aucune réponse du réseau n’est écrite après l’installation. La version active supprime les anciennes versions de son propre cache et l’ancien cache Workbox de sa portée. [Worker](src/pwa/sw.ts) · [Construction et manifeste](vite.config.ts) · [Vite PWA injectManifest](https://vite-pwa-org.netlify.app/guide/inject-manifest)

Le shell hors connexion affiche un message et suspend les soumissions. Les vues de documents cessent d’afficher les résultats précédents pendant la coupure et le réseau est de nouveau interrogé à la reprise. Les mutations sont toujours explicites et aucune file de rejeu n’est enregistrée. Le worker attend lors d’une mise à jour. L’utilisateur choisit de recharger après la fin d’un transfert ou d’une authentification. Un changement de contrôleur provenant d’un autre onglet ne provoque pas de rechargement automatique. [Connectivité](src/pwa/connectivity.ts) · [Coordination des mises à jour](src/pwa/PwaStatus.tsx)

### Audit et vérification locale

L’audit initial signalait cinq entrées de paquets, dont une élevée et quatre modérées. Le frontend utilise React Router 7.18.7, compatible avec React 18 et la version Node du projet. Un override limité à Workbox Build remplace `glob` 11.1.0 par 15.0.2 et résout `minimatch` vers 11.0.11 dans cette chaîne de build. Les parcours du routeur et le build injectManifest ont été revérifiés. `npm audit` retourne zéro vulnérabilité enregistrée pour l’arbre verrouillé au moment du contrôle. Aucun correctif forcé n’a été utilisé. [Verrouillage](package-lock.json) · [Migration React Router](https://reactrouter.com/7.18.7/upgrading/v6)

L’installation par `npm ci`, le contrôle TypeScript et le build de production ont réussi avec Node 24.18.0. La suite Chrome `node frontend/tests/phase3.browser.mjs` a réussi avec Vite sur le port 5173. L’option `--pwa` a également réussi sur le build statique avec réponses API interceptées. Elle a vérifié les ressources en Cache Storage, l’éligibilité à l’installation, le remplacement du cache lors d’une mise à jour, le blocage du rechargement pendant un transfert, l’état hors connexion et l’exclusion de l’atelier du build. La régression des quatre espaces d’aperçu a réussi aux largeurs 320, 390, 768 et 1 440 px. Ces essais valident le navigateur avec des réponses de test. [Suite Chrome](tests/phase3.browser.mjs) · [Frontal de test PWA](tests/pwaFixture.mjs)

La CSP par meta couvre le document compilé, dont la provenance du script, des styles, du worker et des connexions. L’exploitation doit encore confirmer les en-têtes CSP HTTP avec anti-framing, nosniff, HSTS, TLS, la configuration CORS, la politique du worker et le no-store des réponses sensibles. Les cookies sécurisés, la protection CSRF et la révocation réelle exigent les contrats serveur. L’autorisation de `/verify` et l’autorisation de suppression restent en attente de validation avant leur activation. [Vérifications WildFly](SECURITY_TRACEABILITY.md#vérifications-wildfly-à-effectuer)

**Périmètre et attribution.** Les fichiers ajoutés se trouvent dans `frontend/src/pwa/`, `frontend/public/icons/`, `frontend/tests/`, et dans la matrice de traçabilité. Les sessions et gardes, les composants d’authentification et de sélection PDF, le parcours documentaire, les styles, la configuration Vite, les dépendances et la suite navigateur ont été mis à jour dans `frontend/`. ChatGPT (GPT-6) a relu les exigences, généré ces changements et les tests, exécuté les vérifications et rédigé la matrice et le suivi. Les icônes ont été reproduites en PNG à partir du logo SecureProof existant. npm a mis à jour le verrouillage. La validation WildFly et la validation par l’équipe restent à consigner. [Fiche d’attribution](../ATTRIBUTION.md#3-déclaration-de-lusage-des-intelligences-artificielles-ia)

## 14. Validation finale — phase 5

La revue du cahier des charges, du cahier conceptuel et du recueil des besoins couvre les 24 exigences EF et les 58 exigences SEC recensées. La matrice consigne les fonctions branchées, les vues disponibles dans l’atelier et les contrôles serveur attendus. Avec le contrat courant, seuls l’inscription, la connexion, la liste documentaire, le détail et l’import sont branchés. Le statut `REGISTERED` informe de l’enregistrement. La vérification d’intégrité et la suppression administrative restent désactivées. [Traçabilité](SECURITY_TRACEABILITY.md) · [Intégration backend](BACKEND_INTEGRATION.md)

### Corrections finales et preuves locales

- La navigation reprend les liens profonds réellement autorisés après authentification, y compris le détail documentaire pour `VERIFIER`. Le lien d’évitement, le focus lors d’un changement de page et le retour du focus après fermeture du menu mobile ont été vérifiés au clavier.
- Les vérifications asynchrones de sélection PDF sont invalidées à la fermeture de la vue. L’action d’annulation de l’envoi reste accessible pendant le transfert. L’interface rappelle de consulter la liste avant une nouvelle soumission lorsque le premier résultat est incertain.
- La bannière du tableau de bord s’adapte aux écrans étroits. Le détail de distribution de l’atelier relie chaque copie au document source et précise le watermark, le fingerprint et l’empreinte finale. L’horodatage synthétique de téléchargement correspond à l’événement d’audit correspondant. Le rapport identifie la confiance d’attribution comme une estimation technique.

| Vérification | Résultat local |
| --- | --- |
| Installation propre avec Node.js 22.23.5 et `npm ci` | Réussie. Le contenu de `package-lock.json` est resté identique. |
| `npm run typecheck`, `npm run build`, `npm audit` | Réussis. Aucun avis de vulnérabilité signalé par npm audit. Les 10 fichiers de deux builds consécutifs ont les mêmes empreintes SHA-256. Un build séparé a confirmé la configuration de l’origine API HTTPS. |
| Chrome, développement et build avec réponses API interceptées | Connexion, inscription, retours autorisés, rôles actuels, session, chargement, PDF binaire et erreurs. Les situations de concurrence et les réponses tardives ont été rejouées. |
| Chrome, atelier synthétique | 35 combinaisons de page, rôle et état aux largeurs 320, 390, 768 et 1 440 px, soit 140 contrôles. Inspection des rendus desktop et mobile capturés, et vérification des parcours clavier, tableaux, formulaires et confirmations. |
| Chrome, PWA sur frontal statique local | Installabilité, cache des seuls fichiers statiques, nettoyage des anciennes versions, mise à jour différée pendant un transfert, shell hors ligne et exclusion de l’atelier du build. |

Le mode `--production` utilise `dist/` via Vite Preview et le mode `--pwa` sert ces mêmes fichiers sur un frontal statique de test local. Les commandes reproductibles figurent dans le guide. [Guide](README.md) · [Suite Chrome](tests/phase3.browser.mjs) · [Parcours d’aperçu](tests/previewReview.mjs)

### Livraison et prérequis d’exploitation

Le frontend et l’atelier sont prêts pour une revue locale. La démonstration intégrée reste à valider avec WildFly et des comptes synthétiques autorisés. Le contrôle de `http://localhost:8080/api/health` a été refusé à la connexion. Le build fournit les chemins de ressources à la racine, le manifeste et `/sw.js`. La validation de production exige de confirmer le service WAR et son nom, les hôtes et l’origine API, le fallback SPA et ses statuts HTTP, les types MIME, les en-têtes de sécurité, les contraintes de cache et les contrôles serveur des opérations sensibles. [Intégration backend](BACKEND_INTEGRATION.md) · [Vérifications WildFly](SECURITY_TRACEABILITY.md#vérifications-wildfly-à-effectuer)

### Fichiers de la phase 5

| Périmètre | Fichiers dans `frontend/` |
| --- | --- |
| Navigation et accessibilité | `src/app/layouts/PublicLayout.tsx`, `src/app/layouts/WorkspaceLayout.tsx`, `src/app/layouts/useMainFocus.ts`, `src/app/policy.ts`, `src/app/router.tsx`, `src/features/authentication/AuthPages.tsx` |
| Composants et styles | `src/components/ui/DocumentUI.tsx`, `src/components/ui/PdfSubmission.tsx`, `src/components/ui/Primitives.tsx`, `src/styles/globals.css` |
| Distribution et aperçu | `src/features/distributions/DistributionPages.tsx`, `src/types/workspace.ts`, `src/preview/fixtures.ts` |
| Tests et documentation | `tests/phase3.browser.mjs`, `tests/previewReview.mjs`, `README.md`, `BACKEND_INTEGRATION.md`, `IMPLEMENTATION_PLAN.md`, `SECURITY_TRACEABILITY.md` |

**Périmètre et attribution.** ChatGPT (GPT-6) a réalisé la revue et les corrections frontend, écrit la suite de régression de l’atelier, adapté le test de session, exécuté les essais locaux et mis à jour les documents frontend. La confirmation d’autorisation d’usage de l’IA est consignée au §11. Les résultats de recette humaine et de validation WildFly restent à consigner par leurs auteurs. Les modifications sont locales sur `feature/frontend` et limitées à `frontend/`. [Fiche d’attribution](../ATTRIBUTION.md#3-déclaration-de-lusage-des-intelligences-artificielles-ia)

## 15. Raccordement au backend finalisé

La branche locale `feature/frontend-integration` part de `origin/main` à `d16b339` après récupération des références. Les six phases backend, l’intégration frontend historique `f371f9a`, le retrait de l’inscription publique, le passage au cookie dans `afee2dd` et le domaine dans `1b4405d` étaient présents au départ. Le code et les documents de cette phase sont dans `frontend/`.

### Session et parcours reliés

- `login`, `me` et `logout` utilisent le cookie du serveur. La restauration précède le routage. Le CSRF reste en mémoire et accompagne seulement les mutations authentifiées. Un 401 ordinaire déclenche une vérification de session. Le cas `reauthentication-required` conserve la vue et peut reprendre une seule fois l’action déjà confirmée, après saisie du mot de passe et validation de la même identité.
- La déconnexion attend le statut serveur et présente l’échec s’il reste possible que la session soit active. Les changements de session annulent les appels et remontent les vues. Les onglets s’informent via `BroadcastChannel` sans échanger de jeton ni de données personnelles. Le verrouillage local après 15 minutes protège l’affichage. L’expiration serveur reste définie par son cookie et son plafond de 8 h.
- `EMETTEUR`, `DESTINATAIRE`, `ANALYSTE` et `ADMIN` ont une politique commune aux menus et aux routes. Les nouvelles vues intégrées réutilisent les composants de l’interface existante. L’atelier reste indépendant et disponible en développement.
- Les adaptateurs REST couvrent les documents protégés, les résultats et historiques de vérification, les distributions individuelles, les copies du destinataire, les investigations, les utilisateurs, le journal et les indicateurs. Les écrans indiquent les limitations des DTO et respectent le périmètre des métadonnées. [Inventaire de toutes les routes](BACKEND_INTEGRATION.md#inventaire-des-contrats)

### Validation du 8 décembre 2026

| Vérification | Résultat |
| --- | --- |
| Installation et build | `npm ci` propre sous Node.js 22.23.5, `typecheck` et `build` réussis. Aucun avis dans `npm audit`. |
| Chrome et API interceptée | Développement et build. Sessions cookie, CSRF, renouvellement, déconnexion, course entre sessions et connexion récente. Les quatre rôles et toutes les familles d’opérations reliées sont exercés. Trois types de téléchargement PDF ont été vérifiés en lisant les octets reçus. |
| Responsive et PWA | 34 vues d’atelier et cinq vues intégrées, chacune contrôlée à quatre largeurs. Manifest, cache statique, mise à jour différée pendant l’upload, affichage hors connexion et exclusion de l’atelier du build. |
| Lecture publique | Les deux hôtes UI répondent au diagnostic de même origine. L’hôte API distinct n’a pas résolu depuis le poste. L’API locale n’était pas disponible. Les opérations authentifiées restent à tester avec des comptes autorisés. |

Les preuves serveur et les corrections de déploiement sont suivies dans la [transmission WildFly](BACKEND_INTEGRATION.md). Les commandes reproductibles figurent dans le [guide frontend](README.md#build-et-tests). ChatGPT (GPT-6) a réalisé la revue des contrats et des écarts, implémenté le raccordement, adapté et exécuté les suites navigateur et actualisé les quatre documents frontend. Les entrées de la [fiche d’attribution de l’équipe](../ATTRIBUTION.md) sont préservées. La recette humaine de cette branche et l’évaluation de sa contribution restent à consigner par leurs auteurs.
