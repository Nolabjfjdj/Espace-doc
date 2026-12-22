# Moteur rclone pour iOS

Le moteur prévu pour Espace documentaire est le vrai moteur rclone, compilé sous forme de framework natif iOS avec gomobile.

Cette étape construit le framework officiel `github.com/rclone/rclone/librclone/gomobile`. Cette interface expose l'initialisation de rclone et son API RPC, qui permet ensuite d'utiliser les opérations de stockage et les backends enregistrés par rclone, notamment MEGA et crypt.

## Compilation

La compilation nécessite macOS, Xcode, Go et gomobile :

```sh
bash ./scripts/build-rclone-ios.sh
```

Le framework est généré dans :

```
build/rclone-framework/RcloneKit.xcframework
```

La version rclone est fixée par défaut à `v1.73.5`. Elle peut être remplacée avec la variable d'environnement `RCLONE_VERSION`.

## État

- [x] Identifier l'interface gomobile officielle de rclone.
- [ ] Compiler le framework iOS sur GitHub Actions.
- [ ] Ajouter la tranche iOS Simulator.
- [ ] Intégrer le framework à l'application SwiftUI.
- [ ] Relier les opérations RPC au File Provider.
- [ ] Configurer MEGA et crypt sans exposer les secrets.

Le framework construit à cette étape n'est pas encore intégré à l'application et ne connecte aucun compte MEGA.
