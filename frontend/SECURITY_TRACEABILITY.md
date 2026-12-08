# SecureProof — Traçabilité de sécurité et revue fonctionnelle, validation finale

Le recueil des besoins définit les exigences EF au §5 et SEC au §9. Le cahier conceptuel situe la responsabilité du navigateur à la frontière FC-01 et décrit les contrôles de traitement, de persistance et d’exploitation aux frontières FC-02 à FC-08. La phase 5 a revu les 24 exigences EF et 58 exigences SEC, puis répété les vérifications du client et du build avec des données de test. La connexion à `http://localhost:8080/api/health` a été refusée lors de cette validation. [Recueil des besoins §§5 et 9](../docs/recueil_des_besoins.pdf) · [Cahier conceptuel §§4.3–4.6](../docs/cahier_conceptuel.pdf) · [Plan](IMPLEMENTATION_PLAN.md#14-validation-finale--phase-5)

## Exigences SEC

« Vérifié navigateur » désigne le comportement du client dans Chrome avec des réponses de test. « Vérifié localement » désigne un contrôle de source, de build ou de dépendances. Les états partiels précisent la validation serveur attendue.

| Exigence | Comportement requis | Avant la phase 4 | Mesure frontend | Vérification | État final | Dépendance restante |
| --- | --- | --- | --- | --- | --- | --- |
| SEC-AUTH-01 | Comptes individuels et identifiants uniques | Inscription par e-mail | Conserver le flux d’inscription et le traitement du conflit | Conflit 409 simulé | Partiel | Unicité, création et comptes réels |
| SEC-AUTH-02 | Stockage Argon2id selon les paramètres cibles | Mot de passe transmis à l’API | Champs locaux, envoi JSON au serveur autorisé | Revue du transport et des champs | Serveur | Paramètres, hachage et stockage des mots de passe |
| SEC-AUTH-03 | Réponse uniforme, seuil de 5 échecs en 15 min, verrouillage et journalisation | Message commun sur 401, prise en charge de 429 | Conserver les messages neutres et l’indication de délai | 400, 401, 429 et détails privés simulés | Partiel | Verrouillage et audit |
| SEC-AUTH-04 | Minimum 12 caractères et contrôle des mots de passe courants | Minimum sur l’inscription et la création de démonstration | Conserver validation, confirmation et champ masqué | Revue des champs et parcours d’inscription | Partiel | Validation et liste de mots de passe côté serveur |
| SEC-AUTH-05 | Inactivité de 15 min, 8 h au maximum et nouvel identifiant à la connexion | Échéance Bearer et nettoyage sur 401 | Appliquer le premier terme entre échéance, plafond depuis émission et inactivité. Activité utilisateur native, vérification au réveil et aux requêtes. Annuler et purger les données locales | Horloge contrôlée, activité native, expiration et réponse tardive | Vérifié navigateur pour le client | Expiration inactive, rotation et invalidation côté serveur |
| SEC-AUTH-06 | Cookie HttpOnly, Secure et SameSite=Strict | Bearer en mémoire | Conserver le contrat courant avec cookies omis | Vérification du transport et du stockage | Backend dépendant | Session cookie et en-tête Set-Cookie |
| SEC-AUTH-07 | Réauthentification récente sur administration et révocation | Actions indisponibles | Maintenir les actions désactivées | Revue des écrans de confirmation | Backend dépendant | Contrat de réauthentification |
| SEC-AUTH-08 | TOTP pour les rôles concernés | Absent | Aucune étape de confirmation factice | Revue des routes | Backend dépendant | Contrat TOTP |
| SEC-AUTHZ-01 | Rôles explicites et refus par défaut | Trois rôles du contrat serveur et quatre rôles en aperçu | Appliquer la politique aux routes, au menu et à la destination de retour après connexion | Accès direct refusé selon le rôle et reprise d’un lien autorisé pour `VERIFIER` | Vérifié navigateur pour le client | Quatre rôles métier et contrôles REST effectifs sur WildFly |
| SEC-AUTHZ-02 | Autorisation par objet sur document et copie | Détail protégé par l’API | Garder le contrôle côté serveur et les routes sensibles déconnectées | 403/404 simulés, revue de DocumentResource | Partiel | Isolement réel des comptes et autorisation par objet sur vérification/copies |
| SEC-AUTHZ-03 | UUID et réponse uniforme 404 | Validation UUID, 403/404 communs dans la vue | Conserver l’identifiant serveur et la même page d’indisponibilité | Détail et refus simulés | Partiel | Uniformiser les réponses HTTP serveur |
| SEC-AUTHZ-04 | Privilèges DB minimaux et protection de l’audit | Pas d’accès navigateur à la DB | Aucune écriture au journal | Revue des routes | Serveur | Compte DB avec droits minimaux |
| SEC-AUTHZ-05 | Analyses et associations réservées aux rôles autorisés | Espaces analyste/admin de démonstration | Maintenir résultats et preuves hors du client intégré | Menu, accès direct et absence des fixtures dans le bundle | Partiel | Contrats d’analyse et contrôles REST |
| SEC-AUTHZ-06 | Révocation effective dès la prochaine requête | UI de révocation et état de copie synthétiques | Conserver confirmation, limites de la révocation et téléchargements désactivés | Régression des parcours d’aperçu | Backend dépendant | État serveur, contrôle à chaque accès |
| SEC-INT-01 | Références immuables et modifications exceptionnelles auditées | SHA-256 présenté en lecture seule | Conserver le détail et la copie de valeur | DTO validé et interface inspectée | Partiel | Immutabilité et audit durables |
| SEC-INT-02 | UUID v4 produit par un mécanisme sûr | UUID REST affiché | Séparer UUID d’enregistrement et UUID intégré | Inspecter fiche d’origine et fiche protégée | Partiel | Génération et association du marqueur incorporé |
| SEC-INT-03 | HMAC sur l’association UUID/hash | Aucun HMAC à vérifier dans l’UI | Afficher les références et garder les verdicts indisponibles | Revue DTO et vérification | Backend dépendant | Clé distincte et vérification HMAC |
| SEC-INT-04 | HMAC sur fingerprint/destinataire à chaque lecture | Preuves synthétiques isolées | Garder les valeurs protégées hors du client réel | Contrôle du bundle | Backend dépendant | Lecture contrôlée, refus et alerte |
| SEC-INT-05 | Quatre verdicts d’intégrité | Légende et aperçu, aucune vérification réelle | Expliquer que l’empreinte originale est une référence. Ajouter l’état indisponible de l’historique | Revue des quatre états et absence d’appel restreint | Partiel | Extraction, références, comparaison et historique |
| SEC-DATA-01 | HTTPS, TLS 1.2 minimum et HSTS | URL API vérifiée et redirections refusées | Origines explicites, CSP locale et SW dans un contexte sécurisé | Test des URL et des redirections, build et navigateur | Partiel | TLS, certificat, HTTPS et HSTS effectifs |
| SEC-DATA-02 | PDF stockés hors racine web et accès via contrôle | Aucun aperçu actif ni lien public | N’acquérir que les métadonnées et ne générer aucune URL d’objet | Revue du stockage et du code PDF | Partiel | Stockage privé et accès autorisés |
| SEC-DATA-03 | Chiffrement au repos AES-256-GCM | Aucun stockage persistant de document côté client | Conserver la sélection en mémoire | Inspection des stockages navigateur | Serveur | Chiffrement, clés et nonces |
| SEC-DATA-04 | Secrets hors du code et scan CI | Aucun secret applicatif intégré au frontend | Revue du code, options Vite publiques et fixtures de test exclues | Inspection du bundle et de la CI versionnée | Vérifié localement pour le frontend | Secret d’amorçage serveur et contrôle CI au déploiement |
| SEC-DATA-05 | Rotation et versions des clés | Absent du frontend | Conserver les preuves reçues sans gérer de clés | Revue du périmètre | Serveur | Plan de clés et conservation historique |
| SEC-DATA-06 | Aucune PII en clair dans les marqueurs, journaux et erreurs | Erreurs locales, détails RFC non rendus | N’inscrire aucun secret en Web Storage et isoler le nom affiché | Nom HTML synthétique, stockage, erreurs et bundle | Vérifié navigateur pour le client | Absence de PII dans les marqueurs et journaux serveur |
| SEC-DOC-01 | Taille maximale et plafond de 200 pages | Sélection limitée à 20 Mio | Aligner la limite en octets sur le contrôleur, y compris avant transfert | Taille de frontière et rejet au-delà | Partiel | Plafond de pages et rejet serveur |
| SEC-DOC-02 | Signature et structure PDF | Contrôle du préfixe texte | Comparer les cinq octets exacts avant sélection et transfert | Fichier renommé invalide et fichier admissible | Partiel | Parseur structurel |
| SEC-DOC-03 | Rejeter contenus actifs et pièces incorporées | Aucune prévisualisation active | Garder le PDF hors des iframes, objets et URL d’objet | Revue du DOM et du code | Partiel | Rejet de contenus actifs au moteur |
| SEC-DOC-04 | Ressources moteur limitées | Délai client de transfert | Conserver temporisation, annulation et état d’incertitude | Interruption simulée | Partiel | Limites processus, RAM et durée |
| SEC-DOC-05 | Contrôles identiques pour PDF suspects | Sélecteur partagé | Conserver le contrôle octet/taille dans soumission, vérification et import | Régression des formulaires et revue du composant | Partiel | Validation serveur des investigations |
| SEC-DOC-06 | Robustesse watermark mesurée | Fonctions indisponibles hors aperçu | Conserver des états qui n’annoncent aucun résultat réel | Revue des interfaces | Backend dépendant | Moteur et rapport expérimental |
| SEC-DOC-07 | Robustesse fingerprint mesurée | Copies individualisées d’aperçu | Conserver les interfaces et la séparation des données | Régression des copies/distributions | Backend dépendant | Moteur et résultats expérimentaux |
| SEC-DOC-08 | Nom utilisateur exclu des chemins de stockage | Nom transmis comme paramètre Axios | Isoler le rendu textuel et conserver le nom comme donnée, jamais comme URL de fichier | Encodage du paramètre et nom HTML rendu littéralement | Vérifié navigateur pour le client | Nom de stockage indépendant côté serveur |
| SEC-DOC-09 | Traitement dans un processus isolé | Aucun moteur dans le client | Aucun PDF actif intégré, aucune analyse locale simulée | Revue du code et des vues | Serveur | Confinement et isolement WildFly |
| SEC-NR-01 | Opérations liées à l’identité authentifiée | Envoi du Bearer sur mutations protégées | Vérifier la session avant/après les requêtes, annuler les réponses obsolètes | 401, 403 et changement de session simulés | Partiel | Imputation réelle dans l’audit |
| SEC-NR-02 | Rapports horodatés et SHA-256 journalisé | Rapport et empreinte de démonstration | Maintenir export indisponible hors contrat | Rapport dans l’aperçu, bundle sans données | Backend dépendant | Génération et journalisation du rapport |
| SEC-NR-03 | Confiance conditionnée à la concordance et aux HMAC | Verdicts et confiance séparés | Conserver les preuves et les trois états clairement synthétiques | Revue des résultats d’investigation | Partiel | Calcul de confiance et contrôles HMAC |
| SEC-AUD-01 | Événement complet et horodaté UTC | Journal filtrable dans l’aperçu | Garder la consultation en lecture seule et données isolées | Parcours audit et exclusion des fixtures | Partiel | Événements réels et contrat de consultation |
| SEC-AUD-02 | Stockage en ajout seul | Aucune mutation d’audit | Conserver le journal sans écriture | Revue des routes | Serveur | Stockage et privilèges |
| SEC-AUD-03 | Chaînage vérifié périodiquement | Aucun contrôle exposé | Conserver les résultats hors du client sans contrat | Revue des écrans | Serveur | Chaînage durable, vérifications |
| SEC-AUD-04 | Alertes sur refus répétés et HMAC invalide | Messages HTTP locaux | Traiter 401, 403, 429 sans produire d’événement fictif | Réponses simulées | Serveur | Seuils, canaux, alertes |
| SEC-AUD-05 | Rétention 12 mois | Pas de journal local | N’ajouter aucun cache d’audit | Inspection Cache Storage | Serveur | Politique de rétention |
| SEC-AUD-06 | Ancrage indépendant quotidien | Aucun accès navigateur | Conserver l’interface en lecture seule | Revue du périmètre | Serveur | Ancrage et vérification |
| SEC-WEB-01 | CSRF synchronisé et contrôle d’Origin sur mutations cookie | Bearer sans cookie | Conserver l’omission des cookies et le contrat actuel | Vérification des requêtes navigateur | Backend dépendant | Cookie, jeton synchronisé et contrôle d’Origin |
| SEC-WEB-02 | CSP stricte, nosniff et anti-framing | Pas de CSP dans la page | CSP intégrée au build sans unsafe-inline avec connexions déclarées | Build Chrome et vérification de la politique | Partiel | En-têtes HTTP sur WildFly, frame-ancestors, nosniff, CSP du worker |
| SEC-WEB-03 | Sorties encodées | React rend les chaînes en texte | Isoler les noms PDF et conserver les valeurs non fiables hors HTML | Nom HTML de test rendu comme texte | Vérifié navigateur | Encodage serveur pour ses propres sorties |
| SEC-WEB-04 | Jetons hors du stockage Web | Zustand sans persistance | Purger la session et annuler les appels, y compris lors du départ de la page | Web Storage, IndexedDB, cookies et Cache Storage | Vérifié navigateur | Session et révocation serveur |
| SEC-WEB-05 | Jakarta Validation et requêtes JPA paramétrées | Validation sélective des DTO navigateur | Conserver validation des réponses et fichiers | Cas de réponse invalide et sélection | Serveur pour Jakarta/JPA | Validation des entrées et requêtes paramétrées |
| SEC-WEB-06 | Aucun document ou contenu API dans le cache PWA | Workbox configuré, contrôle runtime en attente | Autoriser seulement les ressources publiques du build avec intégrité. Exclure origines externes, API, requêtes authentifiées et routes non SPA | Cache Storage, réseau coupé et précache | Vérifié navigateur | Maintenir les téléchargements hors des chemins SPA |
| SEC-WEB-07 | Audit en CI et correctifs selon la criticité | Audit sans remédiation planifiée | Mettre à jour React Router et la chaîne Workbox/glob de build | `npm audit` relancé après `npm ci` avec Node.js 22.23.5 et tests de régression réussis | Audit local sans avis ouverts à la phase 5 | Intégration dans la CI et délais du projet |
| SEC-WEB-08 | En-tête Cache-Control no-store sur réponses sensibles | Axios demande no-store | Conserver le contrôle de la requête et exclure toutes les réponses API du précache | Inspection requête/cache | Partiel | En-tête de réponse sur les hôtes effectifs |
| SEC-RES-01 | Limites par IP et par utilisateur | 429 traduit, un import simultané dans la vue | Conserver délai, réconciliation et aucun rejeu automatique | 429, interruption et double soumission | Partiel | Limiteurs serveur réels |
| SEC-RES-02 | File moteur bornée et refus 429/503 | Gestion des erreurs de service | Laisser les travaux moteur au serveur | 503 simulé et aucun travail local | Partiel | File et charge serveur |
| SEC-RES-03 | Sauvegardes et restauration | Aucun stockage durable client | Précache public seulement | Inspection du cache | Exploitation | Sauvegarde DB, PDF et clés |
| SEC-RES-04 | RPO/RTO mesurés | Hors du client | Continuité locale de l’interface publique | Shell hors connexion | Exploitation | Objectifs de reprise et tests |
| SEC-RES-05 | Santé de la base, du stockage et du moteur | Liveness de diagnostic seulement | Afficher les erreurs sans simuler une santé complète | 503 et perte réseau simulés | Backend dépendant | Santé des dépendances |
| SEC-RES-06 | Latence et taux d’erreur sous charge mesurés | Délais client | Conserver des limites et des états de transfert distincts | Revue et erreurs navigateur | Exploitation | Mesures de charge API |
| SEC-ARCH-01 | Gestion WildFly privée et authentification dédiée | Console hors SPA | Aucune route ou référence d’accès à la console | Revue des routes | Infrastructure | Exposition et authentification de la console |

Sources de preuve · [Test Chrome](tests/phase3.browser.mjs) · [Session](src/store/authStore.ts) · [API](src/services/apiClient.ts) · [Worker](src/pwa/sw.ts) · [Vite et CSP](vite.config.ts) · [Contrat PDF](../backend/secureproof-pdf-engine/src/main/java/tn/supcom/secureproof/engine/PdfMagicBytesValidator.java)

## Revue des 24 exigences EF

| ID | État de l’interface et écart restant |
| --- | --- |
| EF-01 | Connexion et inscription via Bearer, testées avec réponses de test. Validation IAM réelle à venir. |
| EF-02 | Création, modification, rôle et désactivation représentés. Mutations administratives désactivées. |
| EF-03 | Import PDF binaire branché. Contrôles client sur taille et préfixe. Validation réelle en attente. |
| EF-04 | SHA-256 original et taille affichés depuis le DTO enregistré. |
| EF-05 | Identifiant REST d’enregistrement affiché séparément de l’UUID incorporé. |
| EF-06 | Le parcours cible déclenche la stéganographie lors de l’import. Suivi affiché, API et moteur nécessaires. |
| EF-07 | Empreinte protégée distincte. Champ indisponible avec le seul original. |
| EF-08 | Sélection de PDF à vérifier disponible, extraction indisponible. |
| EF-09 | Contrat de recherche après extraction indisponible. |
| EF-10 | Quatre verdicts expliqués. Consultation `REGISTERED` déconnectée et aucun verdict réel produit. |
| EF-11 | Sélecteur de destinataires disponible dans l’aperçu. Annuaire réel manquant. |
| EF-12 | Watermark pris en compte dans le parcours cible. Moteur manquant. |
| EF-13 | Une copie par destinataire et son lien au document source sont illustrés. Le fingerprint est distinct de l’empreinte finale. Génération et association serveur manquantes. |
| EF-14 | Empreinte de chaque version distribuée affichée dans l’aperçu. Aucune valeur réelle fabriquée. |
| EF-15 | Espace destinataire, détail et états d’accès représentés. Le téléchargement réel reste désactivé en attente du contrôle d’accès à la copie attribuée. |
| EF-16 | Dialogue de révocation, effet limité aux accès futurs. API indisponible. |
| EF-17 | L’investigation distingue quatre verdicts d’intégrité et trois niveaux de confiance, avec preuves de démonstration. |
| EF-18 | Historique des distributions illustré avec un horodatage de téléchargement synthétique lié à l’audit. Historique des vérifications visible avec état indisponible. |
| EF-19 | Journal, filtres et détails de démonstration. API d’audit indisponible. |
| EF-20 | Tableau de bord par rôle. Compteur intégré dérivé de la liste personnelle autorisée. |
| EF-T1 | Comparaison PDFSteg/OPAC requise au moteur et dans les essais. |
| EF-T2 | Robustesse à mesurer sur le corpus. Aucun résultat prérempli dans l’application réelle. |
| EF-T3 | Associations HMAC et rotation exigées au serveur. |
| EF-T4 | Rapport et preuves séparés. Export PDF désactivé en attente du serveur. |

## Preuves de régression de la phase 5

- Chrome en développement et sur le build, avec réponses interceptées. Bearer en mémoire, état privé vidé au changement de session, expiration par `exp`, inactivité et durée absolue, annulation et réponses tardives, affichage littéral des noms de fichiers, erreurs neutres, refus des origines non autorisées et des redirections, envoi binaire validé et absence d’appel aux opérations restreintes. [Suite de test](tests/phase3.browser.mjs) · [Client API](src/services/apiClient.ts)
- Chrome sur frontal statique local. Manifeste installable, cache limité aux ressources statiques vérifiées par empreinte, nettoyage des anciennes versions, absence de réponses sensibles dans le cache et de données de session dans le shell hors ligne, mise à jour différée pendant le transfert. Contrôle du contenu compilé pour l’exclusion de l’atelier et des fixtures. [Frontal PWA de test](tests/pwaFixture.mjs) · [Worker](src/pwa/sw.ts)
- Chrome dans l’atelier. 35 combinaisons de page, rôle et état à quatre largeurs, avec vérifications du clavier, de l’annulation et des confirmations. Les résultats et opérations de cet atelier utilisent des données synthétiques. [Suite d’aperçu](tests/previewReview.mjs)

## Vérifications WildFly à effectuer

- Confirmer TLS 1.2 minimum, TLS 1.3 privilégié, les certificats, la redirection HTTP et HSTS sur les hôtes UI/API.
- Contrôler la CSP HTTP avec `frame-ancestors 'none'`, `X-Content-Type-Options: nosniff`, l’anti-framing, les sources autorisées et la politique du worker. Le build a une CSP de document via meta qui ne peut pas appliquer `frame-ancestors`.
- Vérifier `Cache-Control: no-store` sur les réponses sensibles, les téléchargements autorisés et l’authentification. Confirmer le CORS d’origine, le routage, les MIME de `sw.js`, du manifeste et des icônes et la portée racine de l’application.
- Vérifier les sessions cookie, CSRF, réauthentification, autorisation des rôles et objets, révocation et états d’erreur sur un serveur isolé avant l’activation des fonctions concernées.

Les contrats d’activation et les essais à mener avec des comptes synthétiques sont détaillés dans le document de transmission. [Intégration backend](BACKEND_INTEGRATION.md)
