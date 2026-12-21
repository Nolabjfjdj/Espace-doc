# Espace documentaire

Application iOS destinée à donner accès au stockage distant MEGA depuis l'application Fichiers, avec prise en charge du chiffrement rclone crypt.

## État du projet

Le dépôt contient le premier squelette SwiftUI et un workflow GitHub Actions qui génère le projet Xcode avec XcodeGen puis compile l'application pour le simulateur iOS.

Cette première compilation ne produit pas encore une IPA installable. La signature et l'export IPA seront ajoutés après validation de la configuration de l'application et de ses identifiants de signature.

## Structure

- `EspaceDoc/` : application SwiftUI.
- `project.yml` : configuration XcodeGen.
- `.github/workflows/ios-build.yml` : compilation automatisée sur macOS.

## Étapes prévues

1. Valider la compilation iOS automatisée.
2. Ajouter l'extension File Provider pour l'intégration dans l'application Fichiers.
3. Implémenter l'accès à MEGA.
4. Intégrer le traitement rclone crypt sans exposer les clés dans le dépôt.
5. Ajouter le cache local et la gestion des transferts.
6. Configurer la signature et l'export de l'IPA.

## Sécurité

Ne jamais commiter de certificat, de profil de provisioning, de mot de passe, de jeton MEGA ou de configuration rclone contenant des secrets. Les secrets de signature devront être stockés dans les GitHub Actions Secrets.
