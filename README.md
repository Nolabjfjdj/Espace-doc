# Espace documentaire

Application de stockage distant avec des cibles iOS et Android (Meta Quest) en cours de développement. Le stockage prévu est MEGA avec chiffrement rclone crypt.

## Cible iOS

L'application iOS utilise SwiftUI et prépare une intégration dans l'application Fichiers via File Provider.

- Projet Xcode généré avec XcodeGen.
- Extension File Provider en cours de développement.
- Connexion MEGA, rclone crypt, cache et transferts à intégrer.
- La compilation simulateur ne produit pas encore une IPA installable.

Voir [mobile/README.md](mobile/README.md).

## Cible Android / Meta Quest

Une application Android native séparée est disponible dans `android/`.

- Liste les applications utilisateur installées.
- Ouvre les paramètres système d'une application pour consulter ses informations et les options de stockage proposées par Horizon OS.
- Permet de sélectionner un APK et de lancer l'installateur Android.
- Déclare `android:installLocation="auto"` pour laisser Android choisir un volume d'installation pris en charge.
- Le workflow GitHub Actions compile un APK debug.

Voir [android/README.md](android/README.md).

### Limite de stockage

MEGA et rclone crypt ne deviennent pas une carte SD Android ou un volume adoptable. Les applications ne peuvent pas être exécutées directement depuis le cloud. Le système décide de leur emplacement d'installation et du déplacement éventuel. La connexion MEGA et le déchiffrement rclone crypt restent à intégrer aux deux cibles.

## Sécurité

Ne jamais commiter de certificat, de profil de provisioning, de mot de passe, de jeton MEGA ou de configuration rclone contenant des secrets. Les secrets de signature doivent être stockés dans les GitHub Actions Secrets.
