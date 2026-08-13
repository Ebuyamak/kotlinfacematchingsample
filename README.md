# Kotlin Face Matching Sample

Mini-projet Android (Kotlin + Jetpack Compose), deux fonctionnalités
indépendantes, chacune dans son propre onglet :

1. **Face Matching** — compare deux photos de visage et indique s'il s'agit
   de la même personne. Pas de détection de vivacité (liveness), pas de flux
   caméra temps réel : on prend ou sélectionne deux photos statiques, on
   lance la comparaison, on obtient un score.
2. **OCR pièce d'identité** — lit une CNI (recto/verso) ou un passeport
   (page bio-data) et affiche les informations extraites. Pas de traitement
   au-delà de l'affichage (pas d'envoi réseau, pas de stockage) — uniquement
   OCR + validation + extraction de champs.

Les deux fonctionnalités sont des portages du pipeline validé 
dans l'app Flutter SunuID (mêmes modèles/algorithmes/seuils que le côté
Face Matching ; même logique de validation structurelle que le côté OCR).

## Ce que fait l'app — Face Matching

1. L'utilisateur prend ou choisit deux photos (caméra ou galerie).
2. Pour chaque photo : détection du visage (ML Kit), alignement sur un
   gabarit facial standard (ArcFace) à partir de la position des yeux.
3. Les deux visages alignés sont passés dans un modèle TFLite (ArcFace
   MobileFaceNet) qui produit un vecteur numérique (embedding) par visage.
4. On calcule la similarité cosinus entre les deux vecteurs. Au-dessus du
   seuil → même personne ; en dessous → personnes différentes.

## Ce que fait l'app — OCR pièce d'identité

1. L'utilisateur choisit le type de document (CNI ou Passeport), puis prend
   ou sélectionne la/les photo(s) requise(s) — recto + verso (verso
   optionnel) pour une CNI, une seule photo (page bio-data) pour un
   passeport.
2. ML Kit Text Recognition lit le texte brut de chaque photo.
3. Le texte est validé structurellement (voir plus bas) : si la photo ne
   correspond pas à ce qui est attendu (mauvais document, mauvais côté,
   image illisible), le scan est rejeté avec un message explicite — ça
   bloque vraiment, contrairement au point 5.
4. Si valide : extraction des champs (nom, prénoms, n° de document, dates,
   nationalité, sexe...) par regex (CNI) ou lecture positionnelle du MRZ
   (passeport, et CNI verso si disponible).
5. Si le verso CNI est fourni : le nom lu sur le recto est comparé au nom
   du MRZ, à titre indicatif seulement — un MRZ illisible ou un nom qui ne
   correspond pas n'empêche pas la validation (déjà garantie par le point
   3 des deux côtés).

## Prise en main rapide

1. Ouvrir le dossier avec Android Studio.
2. Laisser Gradle synchroniser (télécharge ML Kit, TensorFlow Lite, Compose).
3. Lancer sur un appareil ou émulateur physique avec caméra — `minSdk = 24`.
4. Aucune permission à accorder manuellement au premier lancement : la
   capture photo délègue à l'appli Caméra du système (pas d'usage direct de
   `Camera2`/`CameraX`, donc pas de permission `CAMERA` requise côté app),
   et la sélection dans la galerie utilise le Photo Picker système (pas de
   permission de stockage requise non plus).

Aucune clé API, aucun compte, aucun backend — tout tourne en local sur
l'appareil.

## Où regarder en premier

Le cœur de la logique de chaque fonctionnalité est dans son propre package
(`facematch/`, `ocr/`), indépendant de l'UI. `MainActivity.kt` héberge un
simple `TabRow` à deux onglets ; `common/` regroupe ce qui est partagé entre
les deux écrans (sélection photo caméra/galerie).

| Fichier | Rôle |
|---|---|
| `MainActivity.kt` | Point d'entrée + onglets (Face Matching / OCR) + écran Face Matching |
| `common/PhotoSlot.kt` | Composant Compose réutilisable : aperçu photo + boutons caméra/galerie |
| `common/CaptureUtils.kt` | Création de l'`Uri` de capture (FileProvider) |
| `facematch/FaceAligner.kt` | Détection de visage (ML Kit) + alignement par les yeux |
| `facematch/BitmapUtils.kt` | Chargement image + correction rotation EXIF + niveaux de gris |
| `facematch/FaceEmbeddingService.kt` | Chargement du modèle TFLite + calcul des embeddings |
| `facematch/FaceMatcher.kt` | Orchestrateur Face Matching : enchaîne tout, applique le seuil |
| `ocr/OcrScreen.kt` | UI Compose OCR (choix du type de document, photos, résultat) |
| `ocr/DocumentScanner.kt` | Orchestrateur OCR : enchaîne OCR → validation → extraction |
| `ocr/CniValidator.kt` | Validation structurelle CNI (bloquante) + extraction des champs recto |
| `ocr/PassportValidator.kt` | Validation structurelle passeport (via MRZ) |
| `ocr/MrzTd1Parser.kt` / `MrzTd3Parser.kt` | Lecture positionnelle du MRZ (CNI / passeport) |
| `ocr/MrzChecksum.kt` | Chiffre de contrôle ICAO 9303 (intégrité du MRZ) |
| `ocr/FuzzyMatch.kt` | Tolérance au bruit OCR (générique, réutilisable au-delà de l'OCR) |
| `ocr/TextRecognizerService.kt` | Wrapper ML Kit Text Recognition |

## Le pipeline en détail

### 1. Chargement image (`BitmapUtils.loadUprightBitmap`)

Décode l'image depuis son `Uri` et corrige l'orientation EXIF (les photos
prises en mode portrait sont souvent stockées "à plat" avec un tag de
rotation — sans cette correction, la détection de visage et l'alignement se
font sur des coordonnées fausses).

### 2. Détection + alignement (`FaceAligner`)

- `detectLargestFace()` : ML Kit en mode `PERFORMANCE_MODE_ACCURATE` avec
  landmarks activés. S'il y a plusieurs visages sur une photo, on garde le
  plus grand (celui qui occupe le plus de pixels).
- `alignFaceByEyes()` : à partir des positions des deux yeux (landmarks ML
  Kit), recadre et fait pivoter l'image pour amener le visage au gabarit
  standard attendu par le modèle ArcFace (112×112, distance inter-oculaire
  ≈ 31,46 % de la largeur du crop, yeux centrés horizontalement, à 46,16 %
  de la hauteur depuis le haut). Ces trois constantes (`EYE_DIST_RATIO`,
  `MID_X_RATIO`, `MID_Y_RATIO`) sont *le* gabarit ArcFace publié par
  InsightFace — n'y touche pas sans savoir ce que tu fais, elles ont été
  vérifiées empiriquement.
- Si l'angle entre les deux yeux dépasse 1°, l'image est pivotée pour
  compenser. La rotation se fait sur une version **paddée par réplication de
  bords** (pas de padding noir) avant d'être recadrée au centre — ça évite
  d'introduire des coins noirs dans l'image finale, qui dégraderaient la
  qualité de l'embedding.
- `fallbackSquareCrop()` : si ML Kit ne renvoie pas de landmarks des yeux
  (rare, mais possible sur un visage très de profil ou mal exposé), on se
  rabat sur un simple recadrage carré centré sur la boîte englobante du
  visage. Moins précis, mais évite un échec pur et simple.

### 3. Niveaux de gris (`BitmapUtils.toGrayscale`)

Le modèle donne de meilleurs scores de similarité quand les deux images sont
en niveaux de gris plutôt qu'en couleur (constaté empiriquement sur SunuID :
gain d'environ +0,04 de similarité cosinus). Les coefficients utilisés
(0,299 R + 0,587 G + 0,114 B) sont volontairement identiques à ceux du
pipeline Flutter d'origine — remplacer par une désaturation Android standard
(`ColorMatrix`, poids BT.709) donnerait un résultat légèrement différent.

### 4. Embedding (`FaceEmbeddingService`)

- Charge une seule fois le modèle `w600k_mbf_float32.tflite` (assets/) —
  ArcFace MobileFaceNet, entrée 112×112×3 en `float32` normalisée sur
  `[-1, 1]`, sortie un vecteur de 512 dimensions.
- **Flip-augmentation** : chaque visage est passé deux fois dans le modèle
  (image normale + son miroir horizontal), les deux vecteurs de sortie sont
  normalisés individuellement (norme L2 = 1) puis additionnés et
  renormalisés. Ça stabilise l'embedding contre le bruit de pose — mesuré à
  +0,05 de similarité cosinus sur des paires de vraies correspondances.
- `cosineSimilarity()` : similarité cosinus classique entre deux vecteurs,
  bornée à `[-1, 1]`.

### 5. Décision (`FaceMatcher`)

`MATCH_THRESHOLD = 0.25f` (cosinus brut, pas rescalé). Ce seuil vient de
mesures réelles sur le pipeline SunuID : les vraies correspondances tombent
généralement entre 0,33 et 0,55+ (0,83 observé sur une paire selfie/selfie
propre), les imposteurs autour de 0 voire négatifs (-0,02 à 0,09 observés).
0,25 laisse une marge de sécurité confortable des deux côtés. **Si tu
recalibres ce seuil sur un nouveau jeu de données, fais-le avec plusieurs
dizaines de paires réelles, pas juste 2-3 exemples.**

## Le pipeline OCR en détail

### 1. Lecture du texte (`TextRecognizerService`)

ML Kit Text Recognition, jeu de caractères latin (couvre FR/EN/PT — les
langues présentes sur une CNI CEDEAO ou un passeport). Retourne le texte
brut détecté sur la photo, sans structure.

### 2. Deux mécanismes de validation, à ne pas confondre

C'était le point de discussion avant d'implémenter cette partie, donc
explicite ici :

- **Validation structurelle par côté** (`CniValidator.validateRecto` /
  `.validateVerso`, `PassportValidator.validate`) — **bloque vraiment**. Si
  le texte reconnu ne contient pas les marqueurs attendus pour ce type/côté
  de document (mots-clés République/CEDEAO, présence des labels attendus,
  numéro de document reconnaissable, ou MRZ structurellement valide), le
  scan est rejeté (`DocumentScanResult.StructureRejected`) et rien n'est
  extrait. Ça évite qu'une photo quelconque (mauvais document, verso
  scanné à la place du recto, image illisible) soit acceptée à tort.
- **Cohérence nom recto ↔ MRZ verso** (dans `DocumentScanner.scanCni`,
  champ `DocumentFields.nameConsistent`) — **ne bloque jamais**. Purement
  informatif, affiché dans le résultat mais sans effet sur l'acceptation.

### 3. Tolérance au bruit OCR (`FuzzyMatch`)

Toute la validation structurelle passe par `FuzzyMatch.containsWithTolerance`
plutôt que des comparaisons exactes, parce que l'OCR fait des fautes
(ex. "Prénoms" lu "Prénomns"). Basé sur la distance de Levenshtein.
Généraliste — pas spécifique aux pièces d'identité, réutilisable pour
toute validation de texte OCR bruité.

**Point d'attention si tu modifies ce fichier** : la version d'origine
(SunuID Flutter) avait un 4e palier de repli qui acceptait n'importe quel
fragment de ≥4 caractères du terme recherché, sans seuil de similarité
réel — ça a produit un vrai faux positif en production (un verso de CNI
accepté comme "autre type de document"). Ce palier n'a pas été repris ici.
N'en rajoute pas un similaire sans comprendre pourquoi il avait été retiré.

### 4. Lecture MRZ (`MrzChecksum`, `MrzTd1Parser`, `MrzTd3Parser`)

Le MRZ ("Machine Readable Zone", les lignes `I<SEN...`/`P<SEN...<<<...` en
bas d'une pièce d'identité) est un format positionnel fixe, normé ICAO 9303
— pas besoin de tolérance floue ici, juste de découper aux bons index.

- **TD1** (`MrzTd1Parser`) : 3 lignes de 30 caractères, format de la CNI
  CEDEAO (verso). Donne numéro de document, nationalité, dates de
  naissance/expiration, sexe, nom/prénoms.
- **TD3** (`MrzTd3Parser`) : 2 lignes de 44 caractères, format standard
  passeport. Même type de champs, plus l'état émetteur.
- **`MrzChecksum`** : chiffre de contrôle ICAO (poids cycliques 7-3-1) —
  permet de savoir si le MRZ lu est fiable (`checksumValid`) plutôt que de
  supposer que l'OCR a bien lu. **Absent du pipeline Flutter d'origine**
  (qui se contente d'une extraction du nom par regex sans vérifier
  l'intégrité) — ajouté ici comme amélioration.
- Les deux parseurs cherchent dans le texte OCR brut des lignes qui
  *ressemblent* à du MRZ (uniquement des caractères `[A-Z0-9<]`, longueur
  proche de l'attendu) via `MrzTd1Parser.extractMrzLikeLines()`, tolèrent
  quelques caractères de trop/manquants (normalisation par troncature/
  padding), puis découpent positionnellement.

### 5. Validation + extraction par type de document

- **`CniValidator`** : `validateRecto`/`validateVerso` consolident (et
  simplifient) `_validateDocumentStructure` du pipeline Flutter — celui-ci
  avait accumulé ~8 regex quasi-identiques pour le numéro de carte au fil
  de patches successifs ; ramené ici à 3 cas génériques réellement
  distincts. `extractRectoFields` porte les regex validées en prod pour
  nom/prénoms/n°/dates/sexe (y compris la tolérance au bruit "Prénomns"
  découverte sur un vrai test terrain), plus l'extraction du lieu de
  naissance (absente du pipeline Flutter, ajoutée ici).
- **`PassportValidator`** : nouveau, pas d'équivalent Flutter. S'appuie
  d'abord sur un MRZ TD3 qui se parse correctement (signal fort et fiable),
  avec un repli sur mots-clés ("PASSPORT"/"PASSEPORT") si le MRZ est
  illisible.

### 6. Orchestration (`DocumentScanner`)

`scanCni(rectoBitmap, versoBitmap?)` et `scanPassport(bitmap)` enchaînent
OCR → validation structurelle (bloquante) → extraction de champs → pour la
CNI avec verso, complète les champs manquants du recto avec les données du
MRZ et calcule le cross-check de cohérence (non bloquant, voir point 2).

## Dépendances clés

| Dépendance | Rôle |
|---|---|
| `com.google.mlkit:face-detection` | Détection de visage + landmarks (yeux) — Face Matching |
| `com.google.mlkit:text-recognition` | Lecture de texte (latin) — OCR |
| `org.tensorflow:tensorflow-lite` | Exécution du modèle ArcFace — Face Matching |
| `androidx.exifinterface` | Lecture de l'orientation EXIF des photos — les deux écrans |
| `androidx.compose.material:material-icons-extended` | Icônes caméra/galerie |
| `io.coil-kt:coil-compose` | Ajoutée mais pas utilisée actuellement (voir "Pistes d'amélioration") |

Le fichier `gradle/libs.versions.toml` centralise toutes les versions —
c'est le seul endroit à modifier pour faire évoluer une dépendance.

## Modèle TFLite (Face Matching uniquement — l'OCR n'utilise pas de modèle ML embarqué, juste ML Kit)

`app/src/main/assets/w600k_mbf_float32.tflite` (~13 Mo) — copié tel quel
depuis le dépôt Flutter SunuID. C'est un modèle ArcFace MobileFaceNet
converti en float32, entrée fixe `(1, 112, 112, 3)`, sortie `(1, 512)`.
Ne pas confondre avec un autre modèle `MobileFaceNet.tflite` plus ancien
(présent dans l'historique du projet Flutter) — celui-là a été abandonné
pour cause de faux positifs, ne pas le réutiliser ici.

Le build Gradle marque explicitement `.tflite` comme non compressé
(`androidResources { noCompress += "tflite" }` dans `app/build.gradle.kts`)
— nécessaire pour que TFLite puisse charger le modèle par memory-mapping
direct depuis l'APK. Si tu ajoutes un autre modèle `.tflite`, ce réglage
s'applique automatiquement (pas besoin de le dupliquer par extension).

## État des tests (au 13/08/2026)

Validé sur appareil physique (Android) :
- **Face Matching** : vrai match et mismatch, séparation nette des scores.
- **OCR CNI** : recto seul et recto+verso, tous les champs correctement
  extraits (nom, prénoms, n°, dates, sexe, nationalité), y compris avec le
  bruit OCR réel rencontré ("Prénomns" au lieu de "Prénoms").

**Pas encore testé** : le flux passeport (`PassportValidator`,
`MrzTd3Parser`, écran OCR en mode "Passeport"). Le code suit strictement la
norme ICAO 9303 TD3 et compile/s'installe sans erreur, mais n'a pas encore
été confronté à un vrai passeport. **À valider avant de considérer cette
partie comme fiable** — si le format MRZ observé diverge (mise en page,
police, qualité d'impression), les positions de découpage dans
`MrzTd3Parser` sont le premier endroit à vérifier.

## Limites connues / hors scope volontairement

- **Pas de liveness** : rien n'empêche de comparer une photo à une photo
  d'une photo (photo d'écran, impression). Normal, ce n'est pas l'objectif
  de ce mini-projet.
- **Un seul visage par photo** : si plusieurs visages sont présents, seul le
  plus grand est utilisé, les autres sont ignorés silencieusement.
- **OCR calibré sur la CNI sénégalaise** : les mots-clés de
  `CniValidator` (République du Sénégal, CEDEAO...) sont spécifiques à ce
  document précis. Pour une CNI d'un autre pays, il faut adapter les
  motifs recherchés dans `validateRecto`/`validateVerso` — le format MRZ
  TD1 sous-jacent, lui, est générique et n'a pas besoin de changer.
- **OCR non testé sur passeport réel** — voir "État des tests" ci-dessus.
- **Pas de gestion de rotation d'écran** : l'état (photos sélectionnées,
  résultat) est stocké dans des `remember {}` Compose simples, donc perdu
  si l'Activity est recréée (rotation, changement de langue système, etc.).
  Pour un usage au-delà de la démo, migrer vers un `ViewModel`.
- **Pas de tests automatisés**. Si vous industrialisez ce projet, priorité
  n°1 : tests unitaires sur `FaceAligner`/`FaceEmbeddingService` (bitmaps
  fixes) et sur `MrzTd1Parser`/`MrzTd3Parser`/`MrzChecksum` (chaînes MRZ
  fixes, faciles à tester sans dépendance Android — ce sont de purs
  découpages de chaînes).

## Pistes d'amélioration (si le projet évolue au-delà de la démo)

- Ajouter un indicateur de qualité de détection (ex. score de confiance
  ML Kit) avant même de tenter l'alignement, pour donner un retour immédiat
  si la photo est inexploitable.
- `io.coil-kt:coil-compose` est déjà en dépendance mais non utilisée —
  prévue si vous ajoutez un jour du chargement d'image depuis une URL
  plutôt que uniquement caméra/galerie locale. Sinon, elle peut être retirée
  sans impact.
- Externaliser `MATCH_THRESHOLD` dans un écran de réglages si le projet doit
  servir à comparer les performances de plusieurs modèles/seuils.
- OCR : si d'autres types de documents doivent être supportés (permis de
  conduire, carte consulaire...), ajouter un `XxxValidator` sur le modèle de
  `CniValidator`/`PassportValidator` plutôt que d'étendre l'un des deux
  existants avec des branches conditionnelles.
- OCR : valider le flux passeport sur un vrai document (voir "État des
  tests").
