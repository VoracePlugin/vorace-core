# Installateur

Un `.exe` pour Windows : il prépare un profil dans le launcher Minecraft officiel (Fabric, le mod Vorace Client, Fabric
API, le serveur dans la liste avec son pack de ressources accepté), puis ouvre le launcher. Le relancer met tout à jour.

Il ne demande aucun compte et ne remplace pas le launcher : le joueur se connecte comme d'habitude.

- Le jeu a son propre dossier (`%APPDATA%\.babel`) : le `.minecraft` du joueur n'est pas touché, à part la version Fabric
  et la liste des profils du launcher (une copie de `launcher_profiles.json` est gardée avant le premier changement).
- Le mod vient de la branche `mod-client-dist` de ce dépôt ; son empreinte est vérifiée avant l'installation.
- Réglages (`reglages.json`, publié sur `mod-client-dist` sous `installateur.json` et relu à chaque lancement) : nom du
  profil, version du jeu, mémoire, **adresse du serveur**, mods de Modrinth à installer en plus.

Compilé et essayé par GitHub Actions (essais sous Linux, puis une vraie installation sur Windows dans un faux `.minecraft`).
À la main : `GOOS=windows GOARCH=amd64 go build -o Babel-Installateur.exe .`

Le `.exe` n'est pas signé : au premier lancement, Windows affiche « Windows a protégé votre ordinateur » ; il faut cliquer
sur « Informations complémentaires » puis « Exécuter quand même ».
