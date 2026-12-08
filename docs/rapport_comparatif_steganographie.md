# SecureProof — Rapport comparatif des techniques de stéganographie PDF (EF-T1 / EF-T2)

## 1. Objet

Le cahier conceptuel (§1.6) prévoit d'étudier deux techniques pour cacher l'identifiant unique
d'un document (UUID v4, 128 bits) dans le PDF, sans modification visible : **PDFSteg** et **OPAC**.
Ce rapport donne les **résultats mesurés** sur l'implémentation Java de SecureProof. Il couvre
la capacité, l'impact visuel, le temps de traitement et la résistance aux modifications, puis
explique le choix retenu.

Toutes les valeurs ci-dessous sont produites par un test automatisé et peuvent être
reproduites (voir §7). Rien n'est repris de la littérature sans avoir été mesuré.

## 2. Ce qui est caché

Les deux techniques écrivent la même charge utile de **184 bits** par copie :

| Champ | Bits | Rôle |
|---|---:|---|
| Magic « SP » | 16 | repérer une copie |
| Version | 8 | évolution du format |
| UUID | 128 | identifiant du document |
| CRC-32 | 32 | rejeter une copie abîmée |

Plusieurs copies sont écrites, et l'extraction essaie toutes les positions possibles. Une copie
intacte suffit donc, même si le reste du document a été modifié.

Le CRC ne détecte que les erreurs accidentelles. **L'authenticité** repose sur le HMAC-SHA-256 de
l'association (document, UUID, hash de l'original, hash de la version protégée), calculé par
le serveur avec une clé versionnée (SEC-INT-02). Le processus de traitement PDF ne voit jamais
cette clé.

## 3. Les deux implémentations

### 3.1 PDFSteg (Klemm & Chen, 2024) : valeurs numériques

- **Porteurs** : les opérandes de **position** du flux de contenu. Ce sont les opérateurs `Td`/`TD`,
  la translation de `Tm`, le crénage dans `TJ`, et les points de `m`, `l` et `re`. Les tailles et
  les couleurs ne sont jamais touchées.
- **Encodage** : 1 bit par opérande, donné par la parité de la valeur exprimée en millièmes.
  La modification est au plus de **0,001 unité** (≈ 0,35 µm).
- **Adaptation par rapport à l'article** : `Td` est un déplacement *relatif*, donc les erreurs
  s'additionnent d'une ligne à l'autre. Sans précaution, le décalage atteignait 0,05 pt en bas de
  page et devenait mesurable. Comme ±1 millième inverse la parité dans les deux sens,
  l'implémentation choisit le sens qui ramène la **dérive cumulée** vers zéro. Le décalage reste
  ainsi borné à 0,001 unité sur toute la page.
- Au plus 4 copies.

### 3.2 OPAC (2026) : superposition de caractères

L'implémentation est une **adaptation** de la méthode publiée, pas une reproduction à
l'identique :

- **Ancre** : pour chaque bit, une copie du caractère visible est superposée **exactement** sur lui,
  en mode de rendu **3 (invisible)**.
- **Encodage** : le bit est porté par un paramètre typographique de cette copie, la montée du
  texte `Ts`. Elle vaut 0,011 pt pour 0 et 0,022 pt pour 1.
- Le positionnement passe par `cm`, et non par `Td`/`Tm`. OPAC n'ajoute donc aucun porteur
  PDFSteg, et les deux techniques restent indépendantes.
- Au plus 2 copies.

## 4. Protocole de mesure

- **Corpus** : rapports texte générés (Times 10 pt, 50 lignes par page, un cadre et un filet par
  page) de 1, 10 et 200 pages. 200 pages est le maximum accepté (SEC-DOC-01).
- **Invisibilité** : la page 1 est rendue à **150 dpi** avant et après insertion. On mesure le PSNR
  et l'écart maximal par canal (0 à 255). Le texte extrait (copier-coller, recherche) est
  comparé ligne à ligne.
- **Temps** : insertion et extraction d'une technique seule, dans le processus déjà chauffé,
  sans le démarrage de la JVM (voir §5.3 pour le temps complet vu par l'utilisateur).
- **Robustesse** : chaque attaque est appliquée au document protégé, qui est ensuite
  ré-enregistré. On regarde si l'UUID est encore extrait.
- **Environnement** : OpenJDK 25.0.5, PDFBox 3.0.8, Windows 11, poste de développement.

## 5. Résultats

### 5.1 Capacité, temps, taille, invisibilité

| Document | Technique | Porteurs | Copies | Insertion (ms) | Extraction (ms) | Taille (+octets) | PSNR p.1 (dB) | Écart max | Texte extrait identique |
|---|---|---:|---:|---:|---:|---:|---:|---:|:---:|
| Rapport texte 1 page (50 lignes) | PDFSTEG | 108 | 0 | — | — | — | — | — | — |
| Rapport texte 1 page (50 lignes) | OPAC | 3541 | 2 | 17 | 5 | +2098 | ∞ (identique) | 0 | oui |
| Rapport texte 10 pages | PDFSTEG | 1080 | 4 | 4 | 2 | +853 | 63.1 | 32 | oui |
| Rapport texte 10 pages | OPAC | 35460 | 2 | 7 | 5 | +2098 | ∞ (identique) | 0 | oui |
| Rapport texte 200 pages (maximum) | PDFSTEG | 21600 | 4 | 32 | 7 | +896 | 63.1 | 32 | oui |
| Rapport texte 200 pages (maximum) | OPAC | 722800 | 2 | 25 | 26 | +2116 | ∞ (identique) | 0 | oui |

Lecture :

- **Capacité** : PDFSteg a besoin d'au moins 184 opérandes de position. Une page de 50 lignes
  n'en offre que 108, donc **PDFSteg ne s'applique pas à un document d'une page**. OPAC dispose
  d'un porteur par caractère visible, soit environ 30 fois plus de capacité sur du texte.
- **Invisibilité d'OPAC** : le rendu est **identique au pixel près**, car le mode 3 ne peint rien.
  Le texte extrait est inchangé : la copie superposée est éliminée comme doublon.
- **Invisibilité de PDFSteg** : PSNR de **63 dB**, alors qu'on considère généralement une
  différence imperceptible au-delà de 40 dB. Le décalage de 0,002 pixel à 150 dpi ne change
  que l'anticrénelage de quelques bords de glyphes. L'écart maximal de 32/255 concerne des
  pixels de bord isolés : aucun pixel ne passe d'encre à papier.
- **Temps** : quelques millisecondes à quelques dizaines de millisecondes, même à 200 pages.
  C'est négligeable devant le démarrage du processus isolé.
- **Taille** : moins de 1 Ko pour PDFSteg (le flux est recompressé), environ 2 Ko pour OPAC.

### 5.2 Robustesse (EF-T2)

| Attaque | PDFSteg seul | OPAC seul | Les deux (import) |
|---|:---:|:---:|:---:|
| Ré-enregistrement complet + métadonnées supprimées | résiste | résiste | résiste |
| Suppression de la dernière page | résiste | résiste | résiste |
| Suppression du texte invisible (Tr 3) | résiste | **perdu** | résiste |
| Arrondi des coordonnées à 0,01 | **perdu** | résiste | résiste |
| Impression + numérisation simulée (pages remplacées par leur image 150 dpi) | **perdu** | **perdu** | **perdu** |

- Les deux techniques ont des **faiblesses opposées**. Un attaquant qui supprime le texte
  invisible élimine OPAC, et un « optimiseur » qui arrondit les coordonnées élimine PDFSteg.
  Avec les deux techniques appliquées, chacune de ces attaques laisse un porteur intact.
- **Impression puis numérisation** : l'hypothèse du cahier conceptuel est **confirmée**. Une
  fois les pages transformées en images, aucun identifiant ne subsiste. Le résultat de la
  vérification est alors « non extractible », jamais « intègre ». La simulation est le cas le
  plus favorable : une vraie numérisation ajoute flou, inclinaison et bruit.
- Une copie modifiée qui porte encore l'identifiant donne « **modifié** », car le SHA-256 diffère.
  C'est vérifié de bout en bout (§5.3).

### 5.3 De bout en bout (WildFly + MySQL, processus isolé)

| Opération | Durée mesurée |
|---|---:|
| Import + validation + double insertion (1 page, 100 lignes) | 1 305 ms |
| Vérification d'un fichier | 548 ms |

L'essentiel de ce temps est le démarrage d'une JVM neuve par traitement. C'est le prix de
l'isolation (SEC-DOC-09) : limite mémoire de 512 Mio, délai de 30 s, environnement vidé et
répertoire privé. Les quatre statuts ont été obtenus sur l'application déployée :

- intègre ;
- modifié ;
- identifiant inconnu (y compris après falsification de la référence en base, avec une alerte
  `SECURITY_ALERT`) ;
- non extractible.

## 6. Décision

**Les deux techniques sont appliquées à chaque import**, PDFSteg d'abord puis OPAC, quand le
document a la capacité nécessaire. Le serveur relit le fichier produit et ne compte une
technique comme appliquée que si l'UUID en est réellement ré-extrait. Si aucune ne s'applique,
l'import est refusé avec la raison `NO_CAPACITY`.

Raisons :

1. **Complémentarité mesurée** (§5.2) : aucune des attaques ciblées testées ne supprime les
   deux marqueurs.
2. **Couverture** : OPAC couvre les documents courts riches en texte. PDFSteg couvre les
   documents surtout vectoriels, avec peu de caractères encodables.
3. **Coût** : le temps et la taille ajoutés sont négligeables (§5.1).

## 7. Limites

- **Impression / numérisation, capture d'écran, re-saisie, conversion vers un autre format** :
  le marqueur est perdu (mesuré pour l'impression simulée). Ces cas relèvent du watermark DCT et
  du fingerprint QIM (EF-12, EF-13), ajoutés à la distribution des copies : leurs mesures et
  leurs propres limites sont au §9.
- **PDF scannés sans texte ni tracés** : aucune des deux techniques n'a de porteurs, et l'import
  est refusé (`NO_CAPACITY`).
- **Attaquant qui connaît les deux techniques** : il peut combiner suppression du texte invisible
  et arrondi des coordonnées. Le document modifié reste alors « non extractible », jamais
  « intègre ».
- Le corpus est synthétique (rapports texte générés). Une campagne sur des PDF réels issus de
  différents logiciels (Word, LaTeX, navigateurs) reste à faire.

## 8. Reproduire les mesures

```bash
cd backend
SECUREPROOF_REPORT=target/report-table.md mvn -pl secureproof-pdf-worker test -Dtest=TechniqueComparisonTest
```

Les assertions de complémentarité et de perte à l'impression simulée sont exécutées à chaque
build (CI). Le tableau n'est écrit que si `SECUREPROOF_REPORT` est défini.

## 9. Watermark et fingerprint des copies distribuées (EF-12, EF-13, EF-T2)

### 9.1 Principe

Une image de 256 × 352 niveaux de gris, dessinée en pleine page avec une opacité nulle sur au
plus 4 pages réparties dans le document. Le **watermark** est un signal étalé sur des
coefficients DCT (détection par corrélation, seuil z ≥ 6). Le **fingerprint** est un code de
64 bits inséré par QIM à des positions pseudo-aléatoires (seuil : 56 bits sur 64). La détection
compare un fichier suspect aux distributions candidates, dont le serveur recalcule les graines.

### 9.2 Mesures

20 distributions par transformation, document de 5 pages. La colonne UUID rappelle la
stéganographie de l'import (§3).

| Transformation | Watermark DCT détecté | Fingerprint QIM retrouvé | UUID (stéganographie) retrouvé |
|---|---:|---:|---:|
| Ré-enregistrement complet + métadonnées supprimées | 100 % | 100 % | 100 % |
| Recompression JPEG des images, qualité 75 | 100 % | 100 % | 100 % |
| Recompression JPEG des images, qualité 50 | 100 % | 100 % | 100 % |
| Recompression JPEG des images, qualité 25 | 100 % | 100 % | 100 % |
| Sous-échantillonnage des images ×0,5 (+ JPEG 75) | 100 % | 100 % | 100 % |
| Suppression des pages 1 et 2 | 100 % | 100 % | 0 % |
| Suppression des images | 0 % | 0 % | 100 % |
| Impression + numérisation simulée (pages remplacées par leur image 150 dpi) | 0 % | 0 % | 0 % |

Fausses alarmes : 0 sur 200 mauvais candidats (z max 2.3, seuil 6.0 ; accord max 42/64, seuil 56/64).
Marquage d'une copie (5 pages) : 28 ms ; taille ajoutée : +16325 octets.

Le rendu des pages marquées est identique au pixel près (150 dpi) et le texte extrait est
inchangé. Un moyennage des couches de deux copies (collusion) laisse les deux watermarks
détectables.

### 9.3 Lecture

- Les marques **résistent** au ré-enregistrement, à la recompression JPEG (jusqu'à la qualité
  25), au sous-échantillonnage ×0,5 et à la suppression de pages.
- La **suppression des images** les efface totalement ; l'UUID du document survit alors mais
  ne désigne aucun destinataire. Cette attaque est facile pour qui connaît le procédé.
- L'**impression suivie d'une numérisation** efface tout. Un attaquant averti peut donc rendre
  l'attribution impossible : l'absence de marque ne prouve rien.
- La **suppression des premières pages** fait perdre l'UUID, car la stéganographie le place au
  début du document ; les marques, réparties, subsistent. À traiter à l'investigation, ou en
  répétant l'UUID sur plusieurs pages.
- Non testés : collusion de plus de deux copies, collusion par différence, transformations
  géométriques, numérisation réelle.

### 9.4 Reproduire

```bash
cd backend
SECUREPROOF_REPORT_MARKS=target/marks-table.md mvn -pl secureproof-pdf-worker test -Dtest=MarkingTest#writeMarkingReport
```

## 10. Corrélation et attribution (EF-17, EF-T4)

Cas obtenus de bout en bout sur l'application déployée (WildFly + MySQL, document d'une page,
deux destinataires) :

| Fichier suspect | Intégrité | Attribution |
|---|---|---|
| Copie d'un destinataire, octets modifiés | modifié | confirmé |
| Copie dont les images sont supprimées | modifié | non concluant |
| Seule la couche de marquage, reportée dans un autre PDF | non extractible | probable |
| Original jamais distribué | non extractible | non concluant |
| Copie réattribuée à un autre compte en base (trigger retiré) | modifié | non concluant + alerte |

La troisième ligne montre pourquoi un fingerprint seul ne confirme jamais : la couche d'une
copie peut être transplantée dans un autre fichier pour accuser son destinataire. Même
« confirmé » reste un résultat technique : qui détient une copie peut la modifier ou la
diffuser depuis un compte compromis. Une analyse a pris moins d'une seconde.
