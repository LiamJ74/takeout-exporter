# Takeout Exporter — conception

## Intention
App de bureau (macOS, Windows, Linux) qui permet à n'importe qui de récupérer ses photos via Takeout, sur son propre compte, et de les envoyer **en direct** (sans stocker l'archive) vers une ou plusieurs destinations : ce disque, disque externe, NAS (SMB/SFTP/WebDAV), cloud (S3/B2, Dropbox, OneDrive, pCloud…), ou le transfert direct de Takeout.

## Objectifs
- Assistant de premier lancement en 5 écrans (connexion, quoi récupérer, où envoyer, rangement, récap + « Lancer ») puis tout automatique.
- Dashboard Material 3 : une carte par export, frise d'état (préparation → prêt → téléchargement → traitement → envoi → terminé), une ligne par destination, actions pause/reprendre/annuler/réessayer, historique, vignettes.
- Dates et GPS restaurés depuis les JSON ; aucun doublon d'une sauvegarde à l'autre ; jamais d'écrasement.
- Option « refaire une sauvegarde tous les 2 mois ».
- FR + EN, accessible, icône zone de notification, notifications natives, lancement au démarrage optionnel, veille empêchée pendant les transferts.

## Anti-objectifs (échec même si « ça marche »)
- Saisir ou stocker un mot de passe Google.
- Nom ou logo Google dans l'app.
- Code dépendant des pages Google éparpillé hors d'un seul module.
- Secret ou binaire Chromium dans le dépôt.
- Supprimer quoi que ce soit (fichiers temporaires compris) tant qu'une destination a échoué. On ne supprime jamais rien chez Google.

## Contraintes
- Electron + TypeScript, SQLite pour l'état.
- Connexion dans un **Chromium séparé** (Chrome for Testing ou Chromium, version fixée, téléchargé + vérifié au build, en `extraResources`), jamais dans une BrowserWindow : profil dédié, piloté par canal privé `--remote-debugging-pipe` (aucun port ouvert ; décision de Liam 2026-12-11, remplace le port aléatoire sur 127.0.0.1), sans `--enable-automation`, `--no-first-run --no-default-browser-check --disable-sync`, ni extensions ni gestionnaire de mots de passe. Navigation hors domaines Google nécessaires bloquée via CDP `Fetch`. Pilotage par `playwright-core` (`launchPersistentContext` avec `ignoreDefaultArgs: true`). Fenêtre masquée sauf action requise. **Connexion** (et toute nouvelle saisie du mot de passe) dans ce même Chromium/profil mais lancé **sans aucun canal de commande** : Google refuse la connexion dans un navigateur piloté (`navigator.webdriver = true`), testé le 2026-12-11 ; connexion détectée par les noms de cookies du profil, puis relance en canal privé.
- rclone embarqué en `rcd` sur 127.0.0.1 avec authentification ; envoi par `rcat` ; progression par `core/stats`.
- Secrets dans le trousseau de l'OS.
- Page Takeout vérifiée ~toutes les 30 min avec délais aléatoires ; pas de tentatives de téléchargement inutiles (quota par archive) ; expiration des liens affichée ; capture + HTML à chaque échec visibles dans le dashboard.
- electron-builder : dmg (x64 + arm64), NSIS, AppImage, deb ; signature/notarisation prêtes mais optionnelles ; mises à jour via GitHub Releases.
- GitHub Actions : tests à chaque push, installateurs à chaque tag.
- Dépôt privé pour l'instant : les mises à jour auto sont codées mais ne fonctionneront qu'une fois le dépôt (ou un dépôt de releases) public — décision de Liam, 2026-12-11.

## Transport de téléchargement — mesuré sur un vrai compte le 2026-12-12
Faits empiriques qui tranchent l'architecture (voir aussi STATUS.md) :
- **Lecture du compte** (liste des exports, parts, tailles, expiration, liens) : marche avec les **cookies seuls** (`fetch` Node), hors fenêtre.
- **Téléchargement d'une archive avec les cookies seuls** : **impossible**, même après ré-authentification — Google renvoie vers la page de mot de passe et sert du HTML, jamais le `.tgz`. Le « flux Range par `fetch` » du plan initial est donc écarté.
- **Téléchargement dans le Chromium dédié connecté** : marche. Un **seul** mot de passe par session ; ensuite **toutes** les parts se téléchargent sans nouvelle saisie, **tant que la fenêtre reste ouverte** (part 9 puis part 2 téléchargés d'affilée, une seule saisie).

## Approches considérées
1. **Retenue : Chromium = transport, flux par photo.** Le front ouvre le Chromium dédié (connecté) et déclenche les parts une par une vers un dossier tampon ; Takeout Exporter lit le `.crdownload` **au fil de l'eau** pendant qu'il grossit → lecture tar en flux → métadonnées → `rclone rcat` **de chaque photo** vers chaque destination → la part est effacée avant la suivante. On n'envoie **jamais le `.tgz`** : les destinations reçoivent les photos rangées. Pic disque = **une part** (taille choisie à la création : 2 Go → pic ~2 Go). Inspiré du mode « direct » de Rafale (`macos/Sources/Rafale/Cloud.swift` : envoi au fil de l'eau, reprise persistée, secrets au Trousseau), à la granularité de la photo.
2. **Transfert serveur à serveur de Takeout vers un cloud de l'utilisateur** (Dropbox/OneDrive/Box/Drive), puis lecture par l'API du cloud : **écarté** — impose un cloud tampon et la place de l'export entier, ce qui casse le principe « en direct, sans intermédiaire » (refus de Liam, 2026-12-12).
3. **Écartée : `fetch` Range direct sur Takeout** (cookies) — Google ré-authentifie, sert du HTML.
4. **Écartée : connexion/téléchargement piloté** (canal privé ou BrowserWindow) — Google bloque (`navigator.webdriver`), qu'on ne masque pas.

## Décisions (prises avec Liam le 2026-12-11)
- **Nom** : Takeout Exporter (dépôt `LiamJ74/takeout-exporter`, privé).
- **Transport = Chromium dédié** (Liam, 2026-12-12) : la fenêtre connectée reste ouverte pendant toute la campagne ; le front y déclenche les téléchargements des parts. Fermer la fenêtre = suspendre (il faudra retaper le mot de passe pour reprendre). Lien de téléchargement d'une part : `https://takeout.google.com/takeout/download?j=<id>&user=<uid>&i=<n>`, `id`/`uid`/nombre de parts lus dans `manage/archive/<id>` avec les cookies.
- **Export = les photos, jamais le `.tgz`** : lecture tar en flux, envoi par photo, archive effacée au fil de l'eau. Pic disque = une part ; taille de part choisie à la création (2 Go recommandé).
- **Toutes les destinations via rclone**, y compris le disque local/externe : un seul chemin d'envoi, de progression, de reprise et d'anti-doublon.
- **JSON avant/après la photo** (parfois dans une autre archive) :
  - JSON reçu avant → gardé en mémoire (petit), appliqué à l'arrivée de la photo ;
  - photo reçue avant son JSON : si son EXIF a déjà date + GPS → envoyée tout de suite ; sinon mise en attente en mémoire, puis dans un tampon disque plafonné ; envoyée dès l'arrivée du JSON ;
  - à la fin de l'export, les photos encore en attente partent avec la date déduite du nom de fichier.
- **Métadonnées** : `exiftool-vendored` ; via stdin/stdout quand le format le permet, sinon fichier temporaire par photo (jamais l'archive entière).
- **Anti-doublon** : SHA-256 par photo et par destination dans SQLite ; nom existant avec contenu différent → suffixe, jamais d'écrasement.
- **« Suppression »** = uniquement nos fichiers temporaires/tampons.
- **Sécurité d'abord** (Liam, 2026-12-11 : « tout doit être sécurisé ») : aucun port de pilotage ouvert, garde de navigation (requêtes, WebSocket, service workers, file://), secrets au trousseau, rclone rcd authentifié sur 127.0.0.1.
- **UI** : Lit + `@material/web` (en maintenance mais fonctionnel), Roboto Flex, Material Symbols (fichiers de polices embarqués).

## Jalons
1. Prototype : lancer le Chromium dédié et se connecter à un vrai compte sur macOS. **Arrêt pour test par Liam.** Si Google bloque : montrer le message, proposer une alternative.
2. Moteur : lecture du `.crdownload` en flux + tar + métadonnées + rclone + SQLite, piloté par le téléchargement du Chromium dédié ; avec fausses archives Takeout, faux serveur lent et destinations de test (dossier, SFTP/WebDAV Docker, disque débranché).
3. Interface : assistant + dashboard.
4. Packaging + CI + README avec captures.

## Laissé au builder
Choix du lecteur tar en flux, schéma SQLite exact, sélecteurs de la page Takeout (isolés dans `src/main/google/`), format des captures d'échec.
