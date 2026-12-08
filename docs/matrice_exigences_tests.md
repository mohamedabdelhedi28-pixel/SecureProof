# SecureProof — Matrice des exigences « Must » et de leurs preuves

Référence : recueil des besoins. État au 8 décembre 2026.

**Statut** : ✅ couvert · 🟡 partiel · ❌ non couvert.
**Preuve** : classe de test automatisé (exécutée par la CI), « BdB » = scénario de bout en bout rejoué à la main sur WildFly 42 + MySQL 8.4 (scripts non versionnés), « Revue » = lecture du code ou de la configuration.

## Exigences fonctionnelles

| ID | Exigence (résumé) | Statut | Preuve |
|---|---|:---:|---|
| EF-01 | Authentification | ✅ | `IdentityStoreTest`, `PasetoAuthFilterTest`, BdB |
| EF-02 | Gestion des comptes et rôles | ✅ | `IdentityStoreTest`, `JpaUserRepositoryTest`, BdB |
| EF-03 | Import d'un PDF | ✅ | `DocumentResourceTest`, `DocumentProtectionServiceTest`, BdB |
| EF-04 / EF-07 | SHA-256 de l'original et de la version protégée | ✅ | `DocumentProtectionServiceTest`, `JpaDocumentRepositoryTest` |
| EF-05 / EF-06 | UUID unique dissimulé (PDFSteg, OPAC) | ✅ | `PdfProcessorTest`, `ProcessPdfEngineTest` |
| EF-08 à EF-10 | Extraction, recherche, quatre verdicts | ✅ | `DocumentProtectionServiceTest`, BdB |
| EF-11 | Choix des destinataires | ✅ | `DistributionServiceTest`, BdB |
| EF-12 / EF-13 | Watermark et fingerprint par distribution | ✅ | `MarkingTest`, `DistributionServiceTest` |
| EF-14 / EF-15 | SHA-256 de chaque copie, téléchargement par son seul destinataire | ✅ | `DistributionServiceTest`, BdB |
| EF-17 | Classement confirmé / probable / non concluant | ✅ | `AttributionTest`, `AnalysisServiceTest`, BdB |
| EF-19 | Consultation filtrée de l'audit | ✅ | `AuditFiltersTest`, `AuditPersistenceTest`, BdB |
| EF-T1 | Comparaison PDFSteg / OPAC | ✅ | `TechniqueComparisonTest`, `rapport_comparatif_steganographie.md` |
| EF-T2 | Rapport de robustesse | 🟡 | `TechniqueComparisonTest`, `MarkingTest` : impression/numérisation **simulée**, aucun essai sur imprimante réelle |
| EF-T3 | HMAC des associations, rotation | ✅ | `IntegrityKeyRingTest` (rotation manuelle) |

## Exigences de sécurité

| ID | Exigence (résumé) | Statut | Preuve ou manque |
|---|---|:---:|---|
| SEC-AUTH-01 | Identifiant unique | ✅ | `JpaUserRepositoryTest` |
| SEC-AUTH-02 | Argon2id | ✅ | `Argon2idHasherTest` |
| SEC-AUTH-03 | Verrouillage après 5 échecs | ✅ | `LoginThrottleTest`, BdB |
| SEC-AUTH-04 | 12 caractères, refus des mots de passe courants | ✅ | `DtoValidationTest`, `CommonPasswordsTest`. Liste intégrée courte, pas une base de fuites |
| SEC-AUTH-05 | Expiration 15 min / 8 h, identifiant renouvelé | ✅ | `PasetoV4PublicTest`, `PasetoAuthFilterTest` |
| SEC-AUTH-06 | Cookie HttpOnly, Secure, SameSite=Strict | ✅ | BdB (en-tête et navigateur) |
| SEC-AUTHZ-01 | Quatre rôles, refus par défaut | ✅ | `AccessRuleTest`, `EndpointSecurityArchitectureTest`, `RolesTest` |
| SEC-AUTHZ-02 / 03 | Contrôle d'appartenance, 404 uniforme | ✅ | `OwnershipGuardTest`, `InputsTest`, BdB |
| SEC-AUTHZ-04 | Compte base à privilèges minimaux | ✅ | Revue `mysql-security.sql`, BdB |
| SEC-AUTHZ-05 | Analyses et fingerprints réservés | ✅ | BdB |
| SEC-INT-01 | Références écrites une seule fois | ✅ | Pas de droit `UPDATE` sur `documents`, colonnes `updatable=false`, BdB |
| SEC-INT-02 | UUID v4 aléatoire | 🟡 | Revue (`UUID.randomUUID`) ; pas de test d'unicité sur 10 000 tirages |
| SEC-INT-03 | HMAC vérifié avant de conclure | ✅ | `IntegrityKeyRingTest`, `DocumentProtectionServiceTest` |
| SEC-INT-05 | Jamais « intègre » si l'extraction échoue | ✅ | `DocumentProtectionServiceTest` |
| SEC-DATA-01 | TLS 1.2 minimum, HSTS, HTTP redirigé | 🟡 | Scripts `deploy/` (HSTS, redirection) ; aucun scan TLS réalisé |
| SEC-DATA-02 | PDF hors racine web, noms aléatoires | ✅ | `PdfStorageTest`, `FilenamesTest` |
| SEC-DATA-04 | Aucun secret dans le code | ✅ | Gitleaks en CI, `KeyLoaderTest` |
| SEC-DATA-06 | Pas de donnée sensible dans marqueurs, journaux, erreurs | ✅ | `LogSanitizerTest`, `GlobalExceptionMapperTest`, `PayloadTest` |
| SEC-DOC-01 | 20 Mo et 200 pages | ✅ | `PdfMagicBytesValidatorTest`, `PdfSafetyValidatorTest` |
| SEC-DOC-02 / 03 / 05 | Structure vérifiée, contenu actif rejeté, mêmes contrôles à l'analyse | ✅ | `PdfSafetyValidatorTest`, `ProcessPdfEngineTest`, BdB |
| SEC-DOC-04 | 30 s, heap 512 MiB, processus 768 MiB | 🟡 | Délai et options JVM testés ; pas de plafond mémoire imposé par le système ni de compte système dédié |
| SEC-DOC-08 | Noms utilisateur jamais utilisés dans les chemins | ✅ | `PdfStorageTest`, `FilenamesTest` |
| SEC-DOC-09 | Processus isolé, réseau désactivé | 🟡 | Processus séparé et environnement vidé testés ; réseau seulement dévié vers un proxy fermé, pas bloqué par le système |
| SEC-NR-01 | Actions rattachées à l'acteur | ✅ | BdB (audit) |
| SEC-NR-03 | « Confirmé » seulement si tout concorde | ✅ | `AttributionTest` |
| SEC-AUD-01 | Champs de chaque événement | ✅ | `ChainedAuditServiceTest`, `AuditPersistenceTest` (la ressource figure dans le détail) |
| SEC-AUD-02 | Journal en ajout seul | ✅ | Droits et triggers, BdB |
| SEC-AUD-04 | Alerte après 10 refus ou échec HMAC | ✅ | `RefusalMonitorTest`, `LoginThrottleTest`, BdB. Compteurs en mémoire, par serveur |
| SEC-WEB-01 | Jeton anti-CSRF et Origin | ✅ | `CsrfPolicyTest`, BdB |
| SEC-WEB-02 | CSP, nosniff, frame-ancestors | 🟡 | API couverte ; l'interface n'a qu'une CSP en balise `meta`, sans `frame-ancestors` en en-tête HTTP |
| SEC-WEB-03 | Sorties encodées | ✅ | Revue (React, aucun `dangerouslySetInnerHTML`) |
| SEC-WEB-04 | Aucun jeton dans localStorage | ✅ | Contrôle navigateur : stockage web vide après connexion |
| SEC-WEB-05 | Requêtes paramétrées, validation | ✅ | `AuditPersistenceTest`, `DtoValidationTest`, revue |
| SEC-WEB-06 / 08 | Rien de l'API en cache, `no-store` | ✅ | Revue du service worker, BdB (en-têtes) |
| SEC-RES-01 | 100 requêtes/min/IP, 5 imports/min | ✅ | `FixedWindowRateLimiterTest`, BdB |
| SEC-RES-02 | File de traitement bornée | ✅ | `AdmissionControlTest` |
| SEC-RES-03 | Sauvegarde quotidienne et restauration testée | ❌ | Ni script ni essai de restauration |
| SEC-ARCH-01 | Console WildFly non exposée | 🟡 | Réglage par défaut de WildFly (127.0.0.1) ; non vérifié sur le serveur cible |

## Limites connues hors tableau

- L'interface web n'appelle l'API que pour la connexion, les documents et l'import. Distributions, copies, vérification, investigations, administration, audit et indicateurs restent à raccorder.
- Les fichiers de travail du moteur PDF sont en clair dans un répertoire privé le temps du traitement.
