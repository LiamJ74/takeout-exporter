# Takeout Exporter

**Récupérez toutes vos photos et envoyez-les où vous voulez** : sur cet ordinateur, un disque externe, un NAS ou un cloud. Takeout Exporter s'occupe de tout, et range vos photos avec leur date et leur lieu de prise de vue.

## Installation

Téléchargez le fichier correspondant à votre ordinateur depuis la page des versions, puis ouvrez-le :

| Système | Fichier |
|---------|---------|
| macOS (Apple Silicon ou Intel) | `Takeout Exporter-x.y.z-arm64.dmg` ou `-x64.dmg` |
| Windows | `Takeout Exporter-Setup-x.y.z.exe` |
| Linux | `Takeout Exporter-x.y.z.AppImage` ou `takeout-exporter_x.y.z_amd64.deb` |

> L'application n'est pas encore signée : au premier lancement, votre système peut demander une confirmation (macOS : clic droit → Ouvrir ; Windows : « Informations complémentaires » → « Exécuter quand même »).

## Comment ça marche

1. **Connectez votre compte** dans la fenêtre qui s'ouvre. Vous vous connectez vous-même : Takeout Exporter ne voit **jamais** votre mot de passe.
2. **Choisissez où envoyer vos photos** (cet ordinateur, un disque externe, un NAS, un cloud) et testez la destination.
3. **Choisissez le rangement** : par année (recommandé), par année et mois, ou la structure d'origine avec les albums.
4. **Cliquez sur « Lancer »**. Takeout Exporter prépare l'export, le télécharge et envoie vos photos au fur et à mesure, avec leur date et leur lieu, **sans remplir votre ordinateur**.
5. Option : **refaire une sauvegarde tous les 2 mois** automatiquement.

Gardez la fenêtre de connexion ouverte pendant les transferts : c'est elle qui télécharge vos archives. Si une destination est indisponible, Takeout Exporter met son envoi « en attente » et réessaie, sans rien supprimer.

_Captures d'écran : voir `docs/captures/` (à venir)._

---

## Développeurs

Prérequis : Node.js 24+, git.

```bash
npm install
npm run fetch-chromium   # télécharge et vérifie le Chromium dédié (jamais committé)
npm run fetch-rclone     # télécharge et vérifie le binaire rclone (jamais committé)
npm test
npm run proto            # prototype de connexion (jalon 1)
npm run engine -- ./sortie   # dev : export Photos → envoi en flux vers un dossier (jalon 2)
npm run dev:app              # lance l'app Electron (jalon 3)
```

Voir `CLAUDE.md` (architecture, règles, conventions) et `STATUS.md` (état du projet).
