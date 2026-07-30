# Kotlin Face Matching Sample

Mini-projet Android (Kotlin + Jetpack Compose) qui compare deux photos de visage
et indique s'il s'agit de la même personne. Pas de détection de vivacité
(liveness), pas de flux caméra temps réel : on prend ou sélectionne deux
photos statiques, on lance la comparaison, on obtient un score.

C'est un portage direct du pipeline de reconnaissance faciale validé en
production dans l'app Flutter SunuID (mêmes modèle, mêmes ratios
d'alignement, même seuil de décision) — donc les résultats sont fiables,
pas une preuve de concept jetable.

## Ce que fait l'app

1. L'utilisateur prend ou choisit deux photos (caméra ou galerie).
2. Pour chaque photo : détection du visage (ML Kit), alignement sur un
   gabarit facial standard (ArcFace) à partir de la position des yeux.
3. Les deux visages alignés sont passés dans un modèle TFLite (ArcFace
   MobileFaceNet) qui produit un vecteur numérique (embedding) par visage.
4. On calcule la similarité cosinus entre les deux vecteurs. Au-dessus du
   seuil → même personne ; en dessous → personnes différentes.

## Prise en main rapide

1. Ouvrir le dossier avec Android Studio (Hedgehog/Iguana ou plus récent).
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

Le cœur de la logique est dans `app/src/main/java/.../facematch/`, indépendant
de l'UI. `MainActivity.kt` n'est qu'une vitrine Compose autour de ces classes.

| Fichier | Rôle |
|---|---|
| `facematch/FaceAligner.kt` | Détection de visage (ML Kit) + alignement par les yeux |
| `facematch/BitmapUtils.kt` | Chargement image + correction rotation EXIF + niveaux de gris |
| `facematch/FaceEmbeddingService.kt` | Chargement du modèle TFLite + calcul des embeddings |
| `facematch/FaceMatcher.kt` | Orchestrateur : enchaîne tout, applique le seuil de décision |
| `MainActivity.kt` | UI Compose (sélection photos, bouton comparer, affichage résultat) |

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

## Dépendances clés

| Dépendance | Rôle |
|---|---|
| `com.google.mlkit:face-detection` | Détection de visage + landmarks (yeux) |
| `org.tensorflow:tensorflow-lite` | Exécution du modèle ArcFace |
| `androidx.exifinterface` | Lecture de l'orientation EXIF des photos |
| `androidx.compose.material:material-icons-extended` | Icônes caméra/galerie |
| `io.coil-kt:coil-compose` | Ajoutée mais pas utilisée actuellement (voir "Pistes d'amélioration") |

Le fichier `gradle/libs.versions.toml` centralise toutes les versions —
c'est le seul endroit à modifier pour faire évoluer une dépendance.

## Modèle TFLite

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

## Limites connues / hors scope volontairement

- **Pas de liveness** : rien n'empêche de comparer une photo à une photo
  d'une photo (photo d'écran, impression). Normal, ce n'est pas l'objectif
  de ce mini-projet.
- **Un seul visage par photo** : si plusieurs visages sont présents, seul le
  plus grand est utilisé, les autres sont ignorés silencieusement.
- **Pas de gestion de rotation d'écran** : l'état (photos sélectionnées,
  résultat) est stocké dans des `remember {}` Compose simples, donc perdu
  si l'Activity est recréée (rotation, changement de langue système, etc.).
  Pour un usage au-delà de la démo, migrer vers un `ViewModel`.
- **Pas de tests automatisés** sur la logique de matching. Si vous
  industrialisez ce projet, écrire des tests unitaires sur `FaceAligner` et
  `FaceEmbeddingService` (avec des bitmaps de test fixes) serait la
  priorité n°1.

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

## Questions

Ce projet a été initialement mis en place en pairant avec Claude (Anthropic)
à partir du pipeline de reconnaissance faciale de l'app Flutter SunuID
(`snid-app-mobile`, services `face_embedding_service.dart` /
`face_compare_service.dart`). En cas de doute sur une valeur ou un
comportement qui semble arbitraire ici, ce dépôt Flutter est la source de
vérité d'origine — le pipeline y a été calibré et validé sur téléphone
physique avant d'être porté ici.
