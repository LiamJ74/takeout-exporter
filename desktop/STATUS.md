# État du projet Takeout Exporter

_Mis à jour : 2026-12-11_

## Fait
- Conception validée : `docs/superpowers/specs/2026-12-11-takeout-exporter-design.md`.
- **Jalon 1 terminé** (plan : `docs/superpowers/plans/2026-12-11-jalon1-prototype-chromium.md`) :
  - socle du dépôt, récupération vérifiée de Chromium (révision 1769402, SHA-256 des 4 plateformes dans `scripts/chromium.lock.json`) ;
  - `src/main/google/` : liste autorisée, lancement du Chromium dédié (`--app`, port CDP aléatoire, garde de navigation, fenêtres ouvertes hors flux refermées), détection de connexion par cookies ;
  - **prototype validé par Liam le 2026-12-11 sur macOS arm64 avec un vrai compte** : connexion acceptée par Google, détectée automatiquement, page Takeout atteinte (`npm run proto`).

- **Connexion en deux temps validée par Liam le 2026-12-11** (macOS arm64, vrai compte) : fenêtre de connexion **sans aucun pilotage** (`src/main/google/signin.ts`, connexion détectée par les noms de cookies du profil), puis relance en **canal privé** sur Takeout : session active, page Takeout chargée normalement. Tests 50/50.

- **Transport de téléchargement tranché le 2026-12-12** (mesuré sur le vrai compte de Liam, 837 Go / 21 parts) :
  - cookies seuls = on **lit** le compte (liste des exports, parts, tailles, expiration) mais on **ne peut pas télécharger** (Google ré-authentifie, renvoie du HTML) ;
  - dans le **Chromium dédié connecté**, un **seul** mot de passe par session, puis **toutes** les parts se téléchargent sans redemande **tant que la fenêtre reste ouverte** (vérifié : part 9 puis part 2) ;
  - décision : **Chromium = transport**, le front déclenche les parts, Takeout Exporter lit le `.crdownload` en flux et envoie **les photos** (jamais le `.tgz`). Cloud tampon serveur-à-serveur **écarté** (casse le principe, refus de Liam).

- **Jalon 2 (moteur) terminé** (plan : `docs/superpowers/plans/2026-12-12-jalon2-moteur.md`, branche `jalon2-moteur`) :
  - fausses archives Takeout, lecture en flux (parts gzip indépendantes → tar continu, effacement d'une part dès lue), appariement photo↔JSON (variantes de nom, GPS 0,0 ignoré, date déduite du nom), exiftool (date/GPS si absents), rangement année/année-mois/origine, SQLite + anti-doublon, envoi rclone (`rcd` 127.0.0.1 authentifié, rcat vers dossier/NAS/cloud), pipeline (destinations « en attente » sur échec, rien supprimé tant qu'une destination a échoué), pilote de téléchargement Chromium ;
  - 89 tests au vert (dont rclone réel vers un dossier local) ; `npm run engine` pour la vérification manuelle sur un vrai compte.
  - **À vérifier manuellement par Liam** : `npm run engine` sur le vrai export (837 Go / 21 parts).

- **Jalon 3 (interface) fait** (plan : `docs/superpowers/plans/2026-12-12-jalon3-interface.md`, branche `jalon3-interface`) :
  - coquille Electron sécurisée (sandbox, contextIsolation, sans nodeIntegration), pont preload à liste fermée, routeur IPC validé ;
  - magasin de config SQLite + secrets au trousseau (safeStorage, jamais en clair ni dans l'IPC), contrôleur de campagne (frise d'état, pause/annuler), test de destination ;
  - i18n FR/EN, assistant 5 écrans, dashboard Material 3 (frise, progression, une ligne par destination, en attente/action requise), bascule assistant↔dashboard ;
  - options système : notification de fin, veille empêchée pendant les transferts, tray (icône à finaliser au jalon 4) ;
  - **UI en HTML+CSS Material 3 maison** (pas `@material/web` : web components instables en happy-dom, une dépendance en moins) ;
  - 128 tests au vert ; `npm run dev:app` pour lancer (build `electron-vite build` OK). **Vérif visuelle manuelle par Liam.**

- **Jalon 4 (packaging + CI) fait** (plan : `docs/superpowers/plans/2026-12-12-jalon4-packaging.md`, branche `jalon4-packaging`) :
  - résolution des binaires embarqués (`resourcesPath` empaqueté, dépôt en dev) ;
  - `electron-builder.yml` : dmg (x64+arm64 par runner), NSIS, AppImage, deb ; Chromium + rclone en `extraResources` (vérifié : `electron-builder --dir` embarque bien les binaires) ; signature optionnelle ;
  - mises à jour auto (electron-updater) codées mais **inactives** (`UPDATES_ENABLED=false`) tant que le dépôt est privé ;
  - GitHub Actions : `ci.yml` (tests 3 OS à chaque push), `release.yml` (installateurs par OS sur tag `v*`) ;
  - README grand public (installation par OS, premier lancement), `docs/captures/` pour les captures. 133 tests.
  - **À faire par Liam** : déposer les captures, configurer la signature (secrets CSC_*), rendre le dépôt public pour activer les mises à jour, et pousser un tag `vX.Y.Z` pour produire les installateurs.

## En cours
- Rien : les 4 jalons sont faits. Reste la vérification manuelle de bout en bout sur le vrai export, et les finitions (captures, signature, publication).

## À faire
- Jalon 3 : UI Electron (assistant + dashboard Material 3).
- Jalon 4 : packaging, CI, README avec captures.

## Limites connues (jalon 2, à traiter plus tard)
- **Reprise = re-téléchargement** : après une interruption ou un échec de destination, relancer re-télécharge l'export (l'archive Takeout reste dispo ~1 semaine) ; l'anti-doublon évite de renvoyer ce qui l'a déjà été. Une vraie reprise (pause/reprise) viendra avec l'UI (jalon 3).
- **Noms de JSON tronqués** : Takeout tronque parfois le nom du JSON annexe (~51 car.). Les variantes courantes (`.json`, `.supplemental-metadata.json`, cas `(1)`) sont gérées ; la troncature ne l'est pas (risque de mauvais appariement si heuristique trop floue). Effet : ces photos sont livrées avec la date déduite du nom au lieu de la date exacte du JSON. À implémenter prudemment plus tard.
- Mineurs (revue du 2026-12-12, différés) : date EXIF écrite en UTC (exif.ts) ; `parseSidecar` ne lit pas `geoDataExif` et `applyMetadata` ne teste que la latitude ; `readParts` sans `try/finally` de nettoyage en cas d'abandon précoce ; port du rcd choisi par probe (TOCTOU, risque faible en mono-utilisateur).

## Problèmes connus
- Domaines bloqués pendant le prototype sans gêne visible : `ogs.google.com` (lanceur d'apps), `ogads-pa.clients6.google.com`, `signaler-pa.googleapis.com`, `www.google.com` (hors captcha/comptes). À réévaluer si une page Takeout casse.
- La fenêtre lancée depuis un terminal peut s'ouvrir derrière les autres (macOS) : l'app devra la mettre au premier plan (jalon 3).
- Cookie de session périmé = faux « connecté » (mineur reporté) ; dossier `chromium/<plateforme>` vide après une extraction ratée (mineur reporté).
- Le binaire Chromium n'est pas signé : à l'installation macOS il faudra le signer avec l'app (jalon 4).

## Décisions
- **Nom : Takeout Exporter**, dépôt privé `LiamJ74/takeout-exporter` (Liam, 2026-12-11).
- **Mises à jour auto** codées mais inactives tant que le dépôt est privé ; elles marcheront quand il (ou un dépôt de releases) sera public (Liam).
- **Chromium officiel (chromium-browser-snapshots, BSD) plutôt que Chrome for Testing** : le binaire `chrome` de CfT est sous les CGU de Chrome (marque Google, redistribution non garantie), alors que Chromium est BSD et sans marque Google.
- **Trousseau de l'OS non utilisé par Chromium** (`--use-mock-keychain` sur macOS, `--password-store=basic` sur Linux, profil en 0700) : sinon, au 1er lancement, macOS demande l'accès à « Chromium Safe Storage » et le réseau reste bloqué tant que la demande est ouverte. Cookies protégés par les droits du dossier (comme Firefox). Piste si besoin : clé maison dans le trousseau.
- **Canal privé au lieu du port CDP** (Liam, 2026-12-11) : le port 127.0.0.1 n'a aucune authentification, tout processus local pouvait piloter la session connectée. Contrepartie : `navigator.webdriver = true` ; on ne le masque pas (pas de contournement des protections de Google). Google refuse effectivement la connexion en canal privé (« Ce navigateur ou cette application ne sont peut-être pas sécurisés », testé le 2026-12-11).
- **Connexion sans pilotage, puis canal privé** (Liam, 2026-12-11) : la fenêtre de connexion n'a aucun canal de commande (Google l'accepte) ; Takeout Exporter détecte la connexion en lisant une copie de la base de cookies du profil (noms seulement, copie effacée aussitôt), ferme la fenêtre, puis relance en canal privé pour Takeout. Contrepartie : pas de garde de navigation pendant la connexion (fenêtre `--app` sans barre d'adresse). Si Takeout redemande le mot de passe, on rouvre la fenêtre sans pilotage. Détection jusqu'à ~30 s après la connexion (Chromium écrit ses cookies par lots).
- **Bandeau « clés API manquantes » masqué** par `GOOGLE_API_KEY=no` etc. dans l'environnement de Chromium.
- **Garde durcie** : WebSocket et service workers bloqués hors liste, images limitées à `lh*.googleusercontent.com`.
- **Toutes les destinations via rclone**, disque local compris : un seul chemin d'envoi/progression/reprise/anti-doublon. **Exception kDrive (Infomaniak)** (Liam, 2026-12-14) : backend natif `engine/kdrive.ts` (API REST Infomaniak, portée de Rafale), car rclone v1.70.3 n'a aucun backend kdrive natif (WebDAV abandonné). Jeton d'API personnel + ID du drive ; envoi simple ≤256 Mo sinon session par morceaux ; `conflict=version` ; `dispatchSender` route `kind==="kdrive"` vers ce backend, le reste vers rclone.
- **Ordre JSON/photo dans le flux tar** : JSON avant → gardé en mémoire ; photo avant son JSON → envoyée tout de suite si son EXIF a déjà date + GPS, sinon mise en attente (mémoire puis tampon disque plafonné) jusqu'au JSON ; en fin d'export, date déduite du nom de fichier.
- **Anti-doublon** : SHA-256 par photo et par destination dans SQLite ; jamais d'écrasement (suffixe si nom pris avec contenu différent).
- **UI** : Lit + @material/web (en maintenance mais fonctionnel), Roboto Flex, Material Symbols embarqués.
