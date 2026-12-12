# FieldApp — Géolocalisation des techniciens et levés de réserves

Application Android (Kotlin) qui :

- affiche les techniciens et les appareils sur une carte Google Maps ;
- déclenche une **notification d'alerte** quand un technicien entre dans un rayon de 200 m autour d'un appareil dont le levé de réserves n'est pas encore fait (geofencing) ;
- permet de mettre à jour le statut de chaque appareil : **Fait / Non fait / Devis** (stocké dans Firestore, en temps réel) ;
- exporte le **retour des techniciens** (statuts Fait / Non fait / Devis) vers Google Drive, au format **CSV (Excel)** ou **PDF**.

## Deux dossiers Google Drive

| Dossier Drive | Rôle | Contenu |
|---|---|---|
| `DepotReserves` | **Entrée** — vous y déposez les réserves à traiter | fichiers `.csv` ou `.xlsx` |
| `RetourTechniciens` | **Sortie** — retours des techniciens | exports `retour_techniciens_*.csv` / `.pdf` |

Flux : vous déposez un fichier Excel/CSV dans `DepotReserves` → bouton **"Importer les réserves depuis Drive"** dans l'app → les appareils apparaissent sur la carte et dans la liste → les techniciens mettent à jour les statuts → bouton **Export** envoie le retour dans `RetourTechniciens`.

Format du fichier déposé (ligne d'en-tête facultative) :

```
Nom;Adresse;Latitude;Longitude;Statut;Technicien;Index compteur;Date du levé;Commentaire
Compteur A12;12 rue des Lilas;48.8566;2.3522;A_FAIRE;;;
```

Note : l'import lit les fichiers CSV et Excel (.xlsx). Un PDF déposé sert d'archive mais n'est pas relu par l'app (l'extraction de texte PDF n'est pas fiable sur mobile).

## Architecture

| Couche | Technologie |
|---|---|
| UI | Activity + RecyclerView + carte Google Maps |
| Données appareils / statuts | Firebase Firestore (collection `appareils`) |
| Alertes de proximité | `GeofencingClient` + `BroadcastReceiver` + notification |
| Export Drive | Google Sign-In + API REST Drive v3 (dossiers `DepotReserves` / `RetourTechniciens`) |

## Prérequis Google Cloud

1. Créer un projet sur [Google Cloud Console](https://console.cloud.google.com).
2. Activer **Maps SDK for Android**, **Drive API**, **Cloud Firestore API**.
3. Créer une **clé API Maps** : Cloud Console > *APIs & Services > Credentials > Create credentials > API key*, puis la restreindre à *Maps SDK for Android* et ajouter le package `com.example.fieldapp` + l'empreinte SHA-1 de la clé de debug (`./gradlew signingReport`). Copier la clé dans un fichier **`local.properties`** à la racine du projet (non versionné, voir `.gitignore`) :
   ```
   MAPS_API_KEY=AIza...votre_cle
   ```
   La clé est injectée dans le manifeste au build via `manifestPlaceholders` (`app/build.gradle.kts`). Ne jamais la committer.
4. Créer un client OAuth (type Android, avec l'empreinte SHA-1 de la clé de signature) et activer le scope **`drive`** (accès complet au Drive du compte connecté) — nécessaire pour que l'app voie les fichiers déposés manuellement dans `DepotReserves` (le scope restreint `drive.file` ne voit que les fichiers créés/ouverts par l'app).
5. Télécharger `google-services.json` et le placer dans `app/`.

## Données Firestore

Collection `appareils`, documents :

```
nom: string, adresse: string,
latitude: number, longitude: number,
statut: "A_FAIRE" | "FAIT" | "NON_FAIT" | "DEVIS",
technicien: string, indexCompteur: string,
dateLeve: string, commentaire: string
```

Règles de sécurité Firestore fournies dans `firestore.rules` (collection `appareils`) — à déployer avec la Firebase CLI :

```
firebase deploy --only firestore:rules
```

## CI (GitHub Actions)

Le workflow `.github/workflows/android-build.yml` compile l'APK debug (`assembleDebug`) sur chaque push sur `main` et chaque pull request. Il exige un secret de dépôt :

- **`GOOGLE_SERVICES_JSON`** : contenu de `google-services.json` **encodé en base64** (Settings > Secrets and variables > Actions > New repository secret), ex. :
  ```
  base64 -w0 app/google-services.json
  ```
  Sans ce secret, la CI utilise le fichier factice `ci/google-services.placeholder.json` : la compilation est vérifiée, mais l'APK résultant ne pointe vers aucun projet Firebase réel.

## Lancement

Ouvrir le projet dans Android Studio, synchroniser Gradle, puis Run sur un appareil/émulateur avec les permissions localisation accordées.

### Versions compatibles (obligatoires)

| Composant | Version requise |
|---|---|
| JDK | **17** (File > Project Structure > SDK Location > Gradle JDK) |
| Gradle | **≥ 8.7** — wrapper fourni : 8.10.2 (`gradle/wrapper/gradle-wrapper.properties`) |
| Android Gradle Plugin | 8.5.2 (défini dans `build.gradle.kts`) |
| Android Studio | 2024.1+ (Jellyfish/Iguana) recommandé |
| compileSdk / targetSdk | 34, minSdk 26 |

Si le projet cloné n'a pas les scripts `gradlew`, exécutez une fois `gradle wrapper --gradle-version 8.10.2` à la racine (ou laissez Android Studio les générer via *File > Settings > Build > Gradle > Wrapper*). Erreur fréquente « Minimum supported Gradle version is 8.7 » = Gradle embarqué trop vieux : pointez Android Studio sur le wrapper du dépôt ou mettez à jour Gradle.
