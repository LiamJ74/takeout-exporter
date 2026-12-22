# Takeout Exporter — Android — Conception

_Rédigé le 2026-12-16. Sibling mobile de galet (desktop). Public : un ingénieur Android qui ne connaît ni galet ni Rafale._

## Intention et pourquoi

Une app Android **grand public** qui récupère les photos Google d'un utilisateur et les envoie vers la destination de son choix (kDrive, NAS, disque, S3), **sans jamais stocker l'archive entière sur le téléphone**.

Le seul moyen officiel d'obtenir les photos originales est **Google Takeout** (l'API Google Photos ne peut plus lire la bibliothèque existante depuis le 31 mars 2025 ; le Picker n'offre pas de « tout sélectionner »). Takeout produit une archive de plusieurs dizaines de Go, découpée en parts. Le problème que l'app résout : **50 Go ne tiennent pas sur un téléphone**. La solution : **streaming part-par-part** — télécharger une part (~2 Go), l'extraire, pousser les photos vers la/les destination(s), effacer la part, passer à la suivante. Stockage de pointe ~2 Go.

**Pourquoi c'est faisable (spike validé le 2026-12-16, SM-F926B / API 35)** : une WebView Android connectée au compte Google télécharge une part Takeout via une simple requête HTTP portant les cookies de session (`CookieManager`). Testé : `takeout-download.usercontent.google.com` → code 200, archive gzip. Contrairement à galet desktop (où les cookies seuls échouaient), sur Android `CookieManager.getCookie(host)` fournit les bons cookies par hôte et Google sert l'archive sans ré-authentifier.

## Objectifs (v1)

- **Front-end moderne natif** (Compose / Material 3, les maquettes validées) : la **seule** page Google que l'utilisateur voit est la **connexion**. Toute l'interaction Takeout (création, état, parts, téléchargement) est faite par le **backend**, invisible ; le front n'affiche que des états (« Création de l'export… », « Google prépare, reviens plus tard », « Prêt », « Expiré »).
- Connexion au compte Google **dans une WebView** (l'utilisateur tape son mot de passe sur la vraie page Google ; l'app ne le lit jamais). C'est la seule WebView du parcours.
- **Création de l'export par le backend** si aucun n'est prêt : replay de la requête de création (produit = Photos, format `.tgz`, parts 2 Go) avec la session. Pas de pilotage de page, pas de « tout sélectionner » (un seul produit, Photos).
- Suivi par le backend de l'état de l'export (création / en préparation / prêt / expiré), reflété dans le front moderne.
- Détection automatique d'un export Takeout Photos prêt.
- Un seul bouton **« Tout transférer »**.
- Transfert **part-par-part** en **tâche de fond** (foreground service), **Wi-Fi uniquement**, avec **reprise** après coupure.
- Extraction des photos de chaque part (tar.gz), **rangement par année** (date lue dans le JSON annexe Takeout).
- Destinations : **kDrive** (natif REST), **SFTP/WebDAV**, **dossier local/SD/USB-C**, **S3/B2** — code des backends réutilisé depuis Rafale Android. Le **local** écrit les **photos extraites** sur le stockage de l'appareil (interne, carte SD, clé USB-C via SAF/`DocumentFile`) — le principe « pas d'archive entière » tient toujours (on stocke les photos, jamais le `.tgz` complet), mais l'utilisateur doit avoir l'espace pour ce qu'il garde.
- **Anti-doublon** par destination (ne pas renvoyer ce qui l'a déjà été).
- **Bilingue FR + EN dès la v1** : tous les textes externalisés (`res/values/strings.xml` + `values-en/`), aucun texte en dur dans le code ; la langue suit celle du système (surchargeable si besoin). Seuls les textes côté Google (écran de connexion) ne sont pas traduits par l'app (ils suivent la langue du compte Google). **v2 : viser le plus de langues possible** — l'externalisation des textes dès la v1 rend l'ajout d'un `values-<lang>/` quasi gratuit par langue.
- **Compatible format pliable / grand écran (fold)** : layout responsive (Compose `WindowSizeClass`), lisible et utilisable aussi bien écran replié que déplié ; pas d'UI figée en largeur téléphone.

## Non-objectifs (v1)

- Réécrire les métadonnées EXIF dans les fichiers (date/GPS injectés) — galet le fait via exiftool ; pas d'équivalent natif simple sur Android. **v1 : on range par année via le timestamp du JSON, sans toucher à l'EXIF du fichier.** (Ceiling connu, upgrade v2.)
- iOS, albums partagés, autres produits Google que Photos.
- Mises à jour auto / publication Play Store (séparé, plus tard).

## Anti-objectifs (un échec même si « ça marche »)

- **Automatiser des clics dans une page Google** (simuler « tout sélectionner », piloter le picker) : interdit, cassant, bannissable. On télécharge seulement les parts que le Takeout de l'utilisateur a produites, via sa session.
- Stocker le mot de passe Google, ou lire le DOM de la page de connexion.
- Afficher un nom ou logo Google dans l'app (le chrome de l'app ; la page Google dans la WebView est son contenu à elle).
- Supprimer quoi que ce soit chez Google.
- Perdre des photos : rien n'est effacé tant qu'une destination est en échec.

## Contraintes (reprises de galet, adaptées Android)

1. **Jamais saisir ni stocker le mot de passe Google.** L'app ne lit jamais les champs de la page de connexion.
2. **Aucun nom ni logo Google dans l'app** (textes, icônes). Seules les URLs/sélecteurs du module Google peuvent le mentionner. Le produit s'appelle « Takeout Exporter » (exception acceptée côté galet).
3. **Tout le code qui dépend des pages Google** vit dans un module isolé (`google/`).
4. **Aucun secret dans le dépôt.** Secrets (jeton kDrive, mots de passe NAS, clés S3) dans **Android Keystore** via EncryptedSharedPreferences — jamais en clair, ni dans les logs, ni en base.
5. **Rien n'est supprimé** (y compris nos fichiers temporaires) tant qu'une destination a échoué. **On ne supprime jamais rien chez Google.**
6. **WebView sans automatisation** : pas de pilotage de clics, pas de masquage. L'utilisateur se connecte lui-même dans la WebView (seule page Google visible). **Lire** les pages du compte (requêtes GET + parsing) avec les cookies de session est autorisé (c'est de la lecture) ; **piloter** la page (cliquer, cocher, simuler « tout sélectionner » dans le DOM) est interdit. **Créer l'export via un replay de requête** (un POST avec la session : produit = Photos, `.tgz`, parts 2 Go) est autorisé — c'est un replay de requête comme le téléchargement des parts, pas du pilotage de DOM ni du « tout sélectionner » (un seul produit). Frontière assumée par Liam (2026-12-21).
7. **Tout doit être sécurisé** : secrets au Keystore ; permissions minimales ; pas de cleartext (HTTPS only) ; pas de contournement des protections Google.

## Approches considérées

**Où tourne le gros du travail ?**
- ❌ *Serveur par utilisateur* (relais cloud) : écarté — trop complexe pour du grand public, et casse le principe « rien ne transite par un tiers ».
- ❌ *Picker API Google* : écarté — pas de « tout sélectionner », sélection manuelle injouable pour 15 ans de photos.
- ✅ **Tout sur le téléphone, part-par-part** : retenu. Pic de stockage ~2 Go, aucun serveur, légal. **Validé par le spike.**

**Structure du code ?**
- ❌ *Mode Takeout dans l'app Rafale existante* : écarté — Rafale est un outil technique (Xposed, torrents) ; mélanger avec un produit grand public nuit aux deux.
- ✅ **App autonome qui réutilise le code des backends cloud de Rafale** (classes Kotlin S3/WebDAV/FTP/SFTP, éprouvées) : retenu (choix de Liam).

**Toolkit UI ?** Jetpack Compose + Material 3 (comme Rafale, et cohérent avec les maquettes validées).

## Le « comment » décidé

### Modules
- `app/` — UI Compose (parcours des 6 écrans validés en maquette), ViewModels, service de fond.
- `google/` — **tout le code dépendant de Google** : WebView de connexion, détection « connecté » (cookies), **création de l'export** (replay de requête), **lecture de l'état** de l'export, **énumération des parts** et téléchargement via session. Méthode portée de galet (`src/main/google/download.ts`) : GET `takeout.google.com/manage` → liste des exports (produit, état « Completed ») ; GET `takeout.google.com/manage/archive/<jobId>` → `jobId`, `userId`, nombre de parts (via les liens `takeout/download?j=…&i=<n>&user=…`). Chaque part a alors une **URL déterministe** `takeout/download?j=<jobId>&user=<userId>&i=<index>` → **aucune action par part**, le bouton « Tout transférer » suffit. (Le `DownloadListener` du spike ne servait qu'à prouver le téléchargement ; la prod dérive les URLs elle-même.)
- `engine/` — indépendant de Google : extraction tar.gz en flux, appariement photo↔JSON, rangement par année, anti-doublon (SQLite/Room), orchestration part-par-part + reprise.
- `cloud/` — backends de destination, **repris de Rafale Android** : kDrive (natif REST, nouveau), SFTP (jsch), WebDAV, S3/B2, local. Interface commune `Destination.send(relPath, stream, size)`.

### Parcours (foreground service)
1. **Connexion** : WebView → compte Google. Détection via cookies de session. Fermeture de la vue une fois connecté — **on ne remontre jamais de page Google** ensuite.
2. **Destinations** : l'utilisateur en ajoute une ou plusieurs ; secrets au Keystore ; bouton « Tester ».
3. **État de l'export** (backend, reflété dans le front moderne — jamais la page Google brute) : le backend lit (GET + parsing) la page « manage » et agit selon l'état :
   - **aucun export Photos prêt** → le backend **crée l'export** (replay de requête : Photos, `.tgz`, 2 Go) ; le front affiche « Création de l'export… ».
   - **export « en préparation »** (cf. capture « Vos fichiers sont en cours de préparation… des heures, voire des jours ») → le front affiche l'attente ; notification quand c'est prêt (l'app peut se fermer entre-temps).
   - **export « Completed »** → le backend lit `manage/archive/<jobId>` pour `jobId`/`userId`/nombre de parts ; les URLs de parts s'en déduisent ; le front affiche « Prêt → Tout transférer ».
   - **export expiré** (~1 semaine, cf. capture « Arrivée à expiration ») → le front propose de recréer ; le backend rejoue la création.
4. **« Tout transférer »** → service de fond. Un **seul flux tar** est alimenté par les parts dans l'ordre (chaque part = gzip indépendant, décompressé puis concaténé — une photo peut chevaucher une frontière de part, d'où le flux continu, pas une extraction part-par-part) :
   a. télécharger la part courante (HTTP, cookies de session, en flux vers un fichier temp) et pousser sa sortie décompressée dans le flux tar ;
   b. à mesure que les entrées tar sortent, pour chaque photo : apparier au JSON annexe → année → pousser vers chaque destination (anti-doublon) ; JSON avant/après la photo géré comme galet (attente courte, sinon année déduite du nom) ;
   c. une part devient **effaçable** quand ses octets décompressés ont été entièrement consommés par le lecteur tar **ET** qu'aucune destination n'est en échec (règle 5) ; pic disque ~1-2 parts, jamais l'export entier ;
   d. enchaîner jusqu'à la dernière part.
5. **Reprise** : état persistant (part en cours, photos envoyées par destination) en SQLite/Room ; après coupure, on reprend à la première part non terminée ; l'archive Takeout reste dispo ~1 semaine.
6. **Terminé** : récap. Rien supprimé côté Google.

### Détails techniques fixés
- Téléchargement : `HttpURLConnection` (ou OkHttp si déjà tiré par un backend), header `Cookie` = `CookieManager.getCookie(url)` **par hôte** en suivant les redirections manuellement (le spike l'a fait), UA = celui de la WebView. Reprise intra-part via `Range` si le serveur le supporte (sinon on re-télécharge la part — ceiling acceptable).
- Extraction : **un seul** `TarArchiveInputStream` alimenté par les parts à la suite — chaque part passée dans un `GzipCompressorInputStream`, les sorties décompressées concaténées (flux concaténant maison, cf. `reader.ts` de galet). On compte les octets décompressés par part pour savoir quand une part est entièrement consommée (→ effaçable). Jamais tout en mémoire ni sur disque en entier.
- **Format d'export requis : `.tgz`** (tar.gz), pas `.zip` (défaut de Takeout). Le texte de guidage dit à l'utilisateur de choisir « .tgz » et des parts de 2 Go.
- kDrive : backend **porté de galet** (`src/main/engine/kdrive.ts`, lui-même porté de Rafale). Jeton d'API personnel + ID numérique du drive au Keystore ; envoi simple ≤256 Mo, sinon **session par morceaux** (resumable) ; `conflict=version` ; `directory_path` crée les dossiers. Les autres backends (SFTP/WebDAV/S3/local) viennent de Rafale Android.
- Session Google expirée en tâche de fond : le service **met en pause**, poste une notification ; l'utilisateur rouvre l'app → re-connexion dans la WebView → **reprise de la part en cours**. C'est le seul point où la promesse « un bouton, sans surveillance » cède (inévitable : un service de fond ne peut pas afficher un login tout seul).
- Rangement : année depuis `photoTakenTime` du JSON Takeout ; fallback = date déduite du nom de fichier (comme galet).
- Anti-doublon : empreinte (taille + nom, ou SHA-256 si besoin) par photo et par destination, en Room.
- Wi-Fi only + reprise : `WorkManager` (contrainte réseau, survit au redémarrage) **ou** foreground service maison — à trancher par le builder (voir plus bas).

## Ce qui reste au builder

- Choix **WorkManager vs foreground service maison** pour l'orchestration (contrainte : Wi-Fi only, reprise après reboot, notification de progression). Recommandation : foreground service + `WorkManager` pour la reprise programmée ; le builder tranche selon la fiabilité observée.
- Forme exacte de l'anti-doublon (taille+nom suffit-il, ou SHA-256) — mesurer le coût sur le flux.
- Mapping précis des classes cloud Rafale réutilisées (noms, signatures) à faire au moment du portage.
- Structure Room (tables état/reprise/anti-doublon).
- **Identité visuelle** : logo + icône de l'app, nom « Takeout Exporter », 100 % neutre — **aucun nom ni logo Google** (règle 2). Cohérent avec le front moderne des maquettes.

## Revue (classes d'entrées à couvrir par les tests du plan)

- Part interrompue en plein téléchargement → reprise (Range) ou re-téléchargement propre, sans photo perdue ni doublon.
- JSON annexe absent ou tronqué (Takeout tronque ~51 car.) → année déduite du nom, photo quand même livrée.
- Une destination échoue, une autre réussit → la part n'est pas effacée ; reprise ne renvoie pas vers la destination OK.
- Session Google expirée en cours de route → re-connexion WebView, reprise de la part en cours.
- Coupure Wi-Fi / passage data → pause, pas de consommation data ; reprise au retour du Wi-Fi.

## Création de l'export par replay — VALIDÉE (spike #2, 2026-12-21, SM-F966B / API 36)

Un POST natif (`HttpURLConnection` + cookies de session) crée réellement un export Photos — réponse `200`, préfixe `)]}'`, nouvel export job renvoyé. Recette confirmée sur l'appareil :

- **Endpoint** : `POST https://takeout.google.com/_/TakeoutUi/data/batchexecute?rpcids=U5lrKc&source-path=/&f.sid=<fsid>&bl=<bl>&hl=fr&_reqid=<n>&rt=c`
- **Corps** (form-urlencoded) : `f.req=<urlencodé>&at=<token>`, avec
  `f.req = [[["U5lrKc","[\"ac.t.st\",[[[\"photos\"]],\"TGZ\",null,5,null,<splitBytes>, … ]]",null,"generic"]]]`
  - **code produit Photos = `"photos"`** ; format **`"TGZ"`** ; `<splitBytes>` = taille de part (2 Go = `2147483648`).
- **Jeton anti-CSRF** `at` = `window.WIZ_global_data.SNlM0e` (lisible sur la page, confirmé). `f.sid` = `FdrFJe`, `bl` = `cfb2h` dans le même objet.
- **En-têtes** : `X-Same-Domain: 1`, `Origin`/`Referer` = `https://takeout.google.com`, UA de la WebView, cookies via `CookieManager`.
- **Détail réseau** : Takeout appelle `fetch(new Request(url, {method:POST, body}))` — le trafic est sur le thread principal (pas de worker). Le polling d'état utilise le rpcid `jODH4c` (toutes les ~1-2 s).

En prod, le backend lit `at`/`f.sid`/`bl` depuis `WIZ_global_data`, bâtit `f.req` lui-même (pas de capture), et POSTe. Pas de pilotage de DOM. Repli si Google change le format : WebView Takeout brève pour la seule création.
