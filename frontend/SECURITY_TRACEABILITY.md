# SecureProof — Traçabilité frontend de l’intégration

La référence est le recueil des besoins (§5 EF, §9 SEC) et la frontière navigateur/API FC-01 du cahier conceptuel. La phase de raccordement couvre les 24 exigences EF et les 58 SEC. Les essais Chrome interceptent les réponses REST. Les preuves du backend figurent dans la matrice d’équipe. La recette authentifiée de cette branche sur WildFly reste ouverte. [Recueil](../docs/recueil_des_besoins.pdf) · [Cahier conceptuel](../docs/cahier_conceptuel.pdf) · [Matrice backend](../docs/matrice_exigences_tests.md)

## Exigences SEC

| ID | Exigence | Preuve frontend ou contrôle restant |
| --- | --- | --- |
| SEC-AUTH-01 | Comptes individuels et identifiants uniques | Comptes existants, liste et création par l’admin. Test simulé de création. Unicité et persistance à vérifier sur WildFly. |
| SEC-AUTH-02 | Stockage Argon2id selon les paramètres cibles | Les mots de passe sont transmis au point de terminaison approuvé. Le stockage Argon2id relève du serveur. |
| SEC-AUTH-03 | Réponse uniforme, seuil de 5 échecs en 15 min, verrouillage et journalisation | Message de connexion uniforme, réponse 429 avec attente du Retry-After. Le verrouillage réel et les alertes relèvent du serveur. |
| SEC-AUTH-04 | Minimum 12 caractères et contrôle des mots de passe courants | Validation de 12 à 128 caractères lors de la création. Contrôle des mots de passe courants au serveur. |
| SEC-AUTH-05 | Inactivité de 15 min, 8 h au maximum et nouvel identifiant à la connexion | Verrouillage de la vue à 15 min, nettoyage et annulation, confirmation d’un 401 via /me. Cookie serveur de 30 min, renouvellement après 10 min et plafond de 8 h. Le verrouillage frontend ne révoque pas le cookie. |
| SEC-AUTH-06 | Cookie HttpOnly, Secure et SameSite=Strict | Axios avec credentials. Test Chrome du cookie synthétique HttpOnly, Secure, SameSite=Strict et Path=/ sur localhost. Vérifier les en-têtes du déploiement authentifié. |
| SEC-AUTH-07 | Réauthentification récente sur administration et révocation | Dialogue et réexécution unique après confirmation de la même identité. Tests simulés de révocation et de changement de rôle après la réponse reauthentication-required. |
| SEC-AUTH-08 | TOTP pour les rôles concernés | Le contrat actuel ne comporte pas de TOTP. Dépendance serveur. |
| SEC-AUTHZ-01 | Rôles explicites et refus par défaut | Garde, menu et destination de retour selon les quatre rôles. Compatibilité admin et refus destinataire testés. Enforcement REST à confirmer avec les comptes isolés. |
| SEC-AUTHZ-02 | Autorisation par objet sur document et copie | Réponses 403/404 traitées sans détail privé. Les vérifications d’objet, la confidentialité des DTO et la propriété des copies restent au serveur. |
| SEC-AUTHZ-03 | UUID et réponse uniforme 404 | UUID validés à l’entrée des routes API. Les refus et absences documentaires partagent une interface neutre. |
| SEC-AUTHZ-04 | Privilèges DB minimaux et protection de l’audit | Privilèges DB et protection du journal appliqués hors navigateur. Reprendre la validation sur l’environnement cible. |
| SEC-AUTHZ-05 | Analyses et associations réservées aux rôles autorisés | Analyses et rapports réservés à l’admin et à l’analyste. Fingerprints et preuves affichés uniquement dans leurs vues autorisées. |
| SEC-AUTHZ-06 | Révocation effective dès la prochaine requête | Confirmation, révocation 204 et retrait de l’action de téléchargement sur 410. Tests interceptés. L’effet réel sur les prochaines requêtes est une preuve serveur. |
| SEC-INT-01 | Références immuables et modifications exceptionnelles auditées | Empreintes d’origine, protégée et de copie affichées en lecture seule. Immutabilité vérifiée au niveau stockage. |
| SEC-INT-02 | UUID v4 produit par un mécanisme sûr | Le client affiche l’UUID d’enregistrement. L’UUID incorporé reste dans le moteur et le serveur. |
| SEC-INT-03 | HMAC sur l’association UUID/hash | L’interface affiche l’état de référence renvoyé et signale son échec. Vérification des associations et clés côté serveur. |
| SEC-INT-04 | HMAC sur fingerprint/destinataire à chaque lecture | État de référence par distribution. Vérification réelle, refus de télécharger et alerte côté serveur. |
| SEC-INT-05 | Quatre verdicts d’intégrité | Les quatre verdicts serveur sont validés par l’adaptateur et testés. Aucun verdict local déduit d’une empreinte. |
| SEC-DATA-01 | HTTPS, TLS 1.2 minimum et HSTS | Origines approuvées, redirections refusées, public HTTPS observé. TLS, HSTS et certificats à confirmer sur chaque hôte. |
| SEC-DATA-02 | PDF stockés hors racine web et accès via contrôle | Téléchargement PDF limité aux versions servies et autorisées. Stockage privé et droits effectifs à vérifier sur WildFly. |
| SEC-DATA-03 | Chiffrement au repos AES-256-GCM | Aucune persistance des PDF côté client. Chiffrement, clés et nonces du stockage côté serveur. |
| SEC-DATA-04 | Secrets hors du code et scan CI | Aucune clé, aucun mot de passe ni cookie PASETO dans le build. Paramètres Vite publics, secrets d’exploitation à contrôler par l’équipe. |
| SEC-DATA-05 | Rotation et versions des clés | Versionnement des clés et rotation hors navigateur. Validation serveur requise. |
| SEC-DATA-06 | Aucune PII en clair dans les marqueurs, journaux et erreurs | Rendu texte, détails Problem Details ignorés, métadonnées destinataire et fingerprint limitées au contrat. Contrôle des marqueurs et journaux au serveur. |
| SEC-DOC-01 | Taille maximale et plafond de 200 pages | Limite locale de 20 Mio pour les sélecteurs. Plafond de pages et validation complète au moteur. Traitement de 413 testé. |
| SEC-DOC-02 | Signature et structure PDF | Vérification locale du préfixe %PDF- à l’envoi et au téléchargement. Structure et conformité validées au moteur. |
| SEC-DOC-03 | Rejeter contenus actifs et pièces incorporées | Le client présente le refus 422 du moteur et ne rend jamais le PDF dans le DOM. Contrôles de contenu côté serveur. |
| SEC-DOC-04 | Ressources moteur limitées | Temps d’attente client distinct pour le traitement PDF. Limites de temps et de processus à vérifier sur l’environnement cible. |
| SEC-DOC-05 | Contrôles identiques pour PDF suspects | Même validation de fichier et de réponse pour vérification et investigation. Le test simule des réponses 415 et 422. |
| SEC-DOC-06 | Robustesse watermark mesurée | Les écrans présentent le watermark et la détection d’après les réponses d’analyse. Robustesse évaluée au moteur sur corpus. |
| SEC-DOC-07 | Robustesse fingerprint mesurée | Le score et les bits concordants proviennent de l’API d’analyse. Résistance aux transformations à vérifier séparément. |
| SEC-DOC-08 | Nom utilisateur exclu des chemins de stockage | Nom envoyé en paramètre par Axios, nom de téléchargement assaini. Chemins de stockage internes au serveur. |
| SEC-DOC-09 | Traitement dans un processus isolé | Isolation du worker côté serveur. Le frontend soumet un PDF binaire et affiche le résultat validé. |
| SEC-NR-01 | Opérations liées à l’identité authentifiée | Opérations transmises avec session. Les événements et acteurs proviennent des réponses d’audit. |
| SEC-NR-02 | Rapports horodatés et SHA-256 journalisé | Affichage de la date et du SHA-256 de rapport, PDF servi par l’API. Horodatage, scellement et audit réels à contrôler. |
| SEC-NR-03 | Confiance conditionnée à la concordance et aux HMAC | Niveaux d’attribution reçus et affichés indépendamment du verdict. Indication des données tronquées et des références invalides. |
| SEC-AUD-01 | Événement complet et horodaté UTC | Journal API et métadonnées autorisées, y compris date UTC, requête et HMAC. Détail et filtres vérifiés avec le double. |
| SEC-AUD-02 | Stockage en ajout seul | Aucune édition du journal dans l’interface. Privilèges et déclencheurs de base examinés côté serveur. |
| SEC-AUD-03 | Chaînage vérifié périodiquement | L’admin peut déclencher la vérification de la chaîne. La planification périodique relève de l’exploitation. |
| SEC-AUD-04 | Alertes sur refus répétés et HMAC invalide | Affichage des alertes reçues et du résultat de contrôle HMAC. Déclenchement et compteurs à vérifier sur le serveur. |
| SEC-AUD-05 | Rétention 12 mois | Rétention côté serveur. L’interface respecte le résultat filtré reçu. |
| SEC-AUD-06 | Ancrage indépendant quotidien | Ancrage persistant côté serveur. Le contrôle d’interface ne prouve pas l’indépendance du stockage. |
| SEC-WEB-01 | CSRF synchronisé et contrôle d’Origin sur mutations cookie | CSRF en mémoire dans Zustand, attaché aux mutations protégées uniquement. Contrat vérifié avec Chrome intercepté. Contrôle d’Origin et prérequêtes à vérifier sur la cible. |
| SEC-WEB-02 | CSP stricte, nosniff et anti-framing | CSP meta dans le build, aucune navigation directe vers le PDF. Confirmer l’anti-framing et les autres en-têtes HTTP de production. |
| SEC-WEB-03 | Sorties encodées | React rend le texte des DTO sans injection HTML. Nom avec balises testé en navigateur. |
| SEC-WEB-04 | Jetons hors du stockage Web | Cookie inaccessible à JavaScript, CSRF en mémoire, aucun secret en Web Storage ou IndexedDB dans les tests. Nettoyage et annulation au changement de session. |
| SEC-WEB-05 | Jakarta Validation et requêtes JPA paramétrées | Paramètres encodés et données validées côté client. Jakarta Validation et JPA paramétré relèvent du backend. |
| SEC-WEB-06 | Aucun document ou contenu API dans le cache PWA | Cache du worker réservé aux assets signés de l’interface, même origine et API exclue. Test du shell hors ligne et de la mise à jour pendant upload. |
| SEC-WEB-07 | Audit en CI et correctifs selon la criticité | Installation sous Node 22, npm audit sans vulnérabilité signalée lors de la validation. Suivi CI à la charge de l’équipe. |
| SEC-WEB-08 | En-tête Cache-Control no-store sur réponses sensibles | Requêtes en no-store, PDF éphémères et URL d’objet libérées. Vérifier les en-têtes des réponses authentifiées sur les hôtes cibles. |
| SEC-RES-01 | Limites par IP et par utilisateur | Code 429 et délai respecté dans les commandes de mutation. Limites réelles côté serveur. |
| SEC-RES-02 | File moteur bornée et refus 429/503 | Code 503, blocage des doubles soumissions et aucune reprise automatique de mutation hors réponse explicite de réauthentification. File bornée côté serveur. |
| SEC-RES-03 | Sauvegardes et restauration | Sauvegarde et restauration côté exploitation. La matrice backend signale une validation manquante. |
| SEC-RES-04 | RPO/RTO mesurés | RPO/RTO à mesurer par l’exploitation. |
| SEC-RES-05 | Santé de la base, du stockage et du moteur | Diagnostic public opérationnel sur les deux origines UI. Le diagnostic lu ne prouve pas l’état détaillé des dépendances. |
| SEC-RES-06 | Latence et taux d’erreur sous charge mesurés | Les délais client sont bornés. Mesures de charge requises en environnement isolé. |
| SEC-ARCH-01 | Gestion WildFly privée et authentification dédiée | Configuration de la console WildFly inchangée. Vérification du réseau de gestion à la charge de l’exploitation. |

## Exigences EF

| ID | Couverture frontend et dépendances |
| --- | --- |
| EF-01 | Connexion, restauration, renouvellement et déconnexion par le contrat cookie. |
| EF-02 | Liste des comptes, création administrateur, rôle et statut. Connexion récente et refus d’auto-modification. |
| EF-03 | Import PDF binaire, limite de 20 Mio et relecture de la fiche après 201. |
| EF-04 | SHA-256 original fourni par le serveur et affiché sur la fiche. |
| EF-05 | UUID d’enregistrement visible. UUID incorporé généré et conservé au serveur. |
| EF-06 | Protection automatique à l’import. Techniques lues dans la fiche. Comparaison au moteur. |
| EF-07 | SHA-256 protégé et téléchargement autorisé de cette version. |
| EF-08 | Vérification d’un PDF binaire. Extraction côté moteur. |
| EF-09 | Résolution et métadonnées si divulguées par l’API. |
| EF-10 | Quatre verdicts testés, techniques détectées, référence altérée explicitement signalée. |
| EF-11 | Destinataires actifs et sélection de 1 à 10 comptes pour une version protégée. |
| EF-12 | Création de copies individualisées. Watermark réalisé au moteur. |
| EF-13 | Un enregistrement par destinataire. Identifiant fingerprint réservé au rôle autorisé. |
| EF-14 | SHA-256 de la copie sur l’historique autorisé. |
| EF-15 | Le destinataire ouvre sa liste et télécharge sa propre copie par l’API. |
| EF-16 | Révocation avec confirmation et connexion récente, effet visible via état et HTTP 410. |
| EF-17 | Intégrité et attribution indépendantes, preuves du résultat initial, état de troncature. |
| EF-18 | Historique des distributions et des vérifications par UUID document, compteurs de téléchargement. |
| EF-19 | Journal filtré, pagination serveur, détail et vérification de la chaîne. |
| EF-20 | Indicateurs du serveur par rôle. |
| EF-T1 | Comparatif PDFSteg/OPAC à la charge du moteur et du rapport expérimental. |
| EF-T2 | Robustesse watermark/fingerprint évaluée avec le corpus backend. |
| EF-T3 | Intégrité des références affichée. Association HMAC et rotation relèvent du serveur. |
| EF-T4 | Investigation et rapport PDF, SHA-256 affiché et téléchargement refusé si l’intégrité est compromise. |

## Preuves et recette suivante

- [Suite Chrome](tests/phase3.browser.mjs) · [Double de contrat cookie](tests/cookieApiFixture.mjs) · [Revue des quatre rôles](tests/previewReview.mjs)
- [Session et annulation](src/store/authStore.ts) · [Transport sans cache](src/services/apiClient.ts) · [Worker](src/pwa/sw.ts)
- [Recette WildFly, origines, en-têtes et limites du contrat](BACKEND_INTEGRATION.md#hébergement-wildfly)
