# Espace documentaire pour Meta Quest

Cette cible Android est indépendante de la cible iOS existante.

## Première version

- Liste les applications utilisateur installées sur le Quest.
- Ouvre la page système de chaque application pour consulter ses informations et utiliser les actions que Horizon OS autorise, dont le déplacement éventuel vers un stockage externe.
- Permet de sélectionner un APK et de transmettre le fichier à l’installateur système Android.
- Déclare `android:installLocation="auto"` pour que le système puisse choisir un emplacement pris en charge pour Espace documentaire elle-même.

## Limites Android / Horizon OS

Un dossier MEGA ou rclone crypt n’est pas un volume de stockage Android adoptable. Les applications ne peuvent donc pas être exécutées directement depuis le cloud. Le Package Manager décide du volume d’installation parmi ceux que le système reconnaît. Le déplacement d’une application existante dépend de son manifeste, du volume disponible et des règles du système.

La liste affiche volontairement « Taille non disponible » pour le moment : le calcul fiable de la taille des applications n’est pas encore implémenté.

## Compilation

Le workflow GitHub Actions `.github/workflows/android-quest-build.yml` compile un APK debug avec Java 17 et Gradle 8.9. Le fichier est publié comme artefact de workflow.

Pour compiler localement avec Android SDK installé :

```sh
cd android
gradle :app:assembleDebug
```

Le build actuel est une première base Android. La connexion MEGA, rclone crypt, la navigation dans les dossiers distants et le téléchargement des APK depuis le cloud restent à intégrer.
