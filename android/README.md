# Espace documentaire pour Meta Quest

Cette cible Android est indépendante de la cible iOS existante.

## Première version

- Liste les applications utilisateur installées sur le Quest.
- Indique si Android signale chaque application comme installée sur le stockage interne ou externe.
- Ouvre la page système de chaque application pour consulter ses informations et utiliser les actions que Horizon OS autorise, dont le déplacement éventuel vers un stockage externe.
- Permet de sélectionner un APK et de transmettre le fichier à l’installateur système Android.
- Permet d’importer un fichier `rclone.conf`, d’en détecter les sections remotes et de conserver son contenu chiffré localement avec une clé Android Keystore (AES-GCM).
- Intègre `librclone` via gomobile pour initialiser rclone avec la configuration importée et parcourir les dossiers des remotes avec l’API RPC `operations/list`.
- Télécharge les fichiers sélectionnés depuis un remote rclone dans un cache privé de l’application, puis demande à Android de les ouvrir avec une application compatible via `FileProvider`.
- Réutilise les fichiers déjà présents dans le cache au lieu de les télécharger à nouveau.
- Permet de choisir un dossier local ou USB avec le sélecteur Android, de conserver l’autorisation après redémarrage, de naviguer dans les sous-dossiers, d’afficher les fichiers et d’ouvrir les fichiers compatibles.
- Déclare `android:installLocation="auto"` pour que le système puisse choisir un emplacement pris en charge pour Espace documentaire elle-même.

## Limites Android / Horizon OS

Un dossier MEGA ou rclone crypt n’est pas un volume de stockage Android adoptable. Les applications ne peuvent donc pas être exécutées directement depuis le cloud. Le Package Manager décide du volume d’installation parmi ceux que le système reconnaît. Le déplacement d’une application existante dépend de son manifeste, du volume disponible et des règles du système.

L’indication interne/externe provient du statut communiqué par Android et ne garantit pas qu’un déplacement soit autorisé. La liste affiche encore « Taille non disponible » : le calcul des tailles d’applications n’est pas implémenté.

## Compilation

Le workflow GitHub Actions `.github/workflows/android-quest-build.yml` compile un APK debug avec Java 17 et Gradle 8.9. Le fichier est publié comme artefact de workflow.

Pour compiler localement avec Android SDK installé :

```sh
cd android
gradle :app:assembleDebug
```

La connexion utilise les backends fournis par la configuration rclone importée (notamment MEGA et crypt si les remotes correspondants y sont définis). La navigation et le téléchargement distant sont intégrés. Les fichiers téléchargés sont conservés dans le cache privé de l’application : Android peut le vider lorsqu’il manque de place ou lorsque l’utilisateur vide le cache. L’ouverture dépend d’une application installée qui accepte le type MIME du fichier.

Le workflow compile `librclone` en AAR avec gomobile et le place dans `android/app/libs` avant la compilation Gradle. Pour compiler localement, il faut Go 1.26, Android SDK/NDK et gomobile, puis générer `android/app/libs/rclone.aar` avec la même commande gomobile que dans `.github/workflows/android-quest-build.yml`.
