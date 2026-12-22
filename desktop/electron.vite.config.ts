import { defineConfig, externalizeDepsPlugin } from "electron-vite";
import { resolve } from "node:path";

// Build Electron : processus principal, preload, et rendu (Lit) bundlés séparément.
// externalizeDepsPlugin : les dépendances Node (playwright-core, exiftool-vendored, tar-stream…) sont requises
// au runtime, pas bundlées — indispensable pour le processus principal.
export default defineConfig({
  main: {
    plugins: [externalizeDepsPlugin()],
    build: {
      lib: { entry: resolve(__dirname, "src/main/app.ts") },
    },
  },
  preload: {
    plugins: [externalizeDepsPlugin()],
    build: {
      // Preload en CJS (requis avec sandbox: true) ; nom fixe preload.js référencé par app.ts.
      lib: { entry: resolve(__dirname, "src/preload/preload.ts") },
      rollupOptions: { output: { format: "cjs", entryFileNames: "preload.js" } },
    },
  },
  renderer: {
    root: resolve(__dirname, "src/renderer"),
    build: {
      rollupOptions: { input: resolve(__dirname, "src/renderer/index.html") },
    },
  },
});
