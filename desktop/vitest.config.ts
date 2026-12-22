import { defineConfig } from "vitest/config";

// Les tests du rendu (composants Lit) tournent en happy-dom ; le reste en Node.
export default defineConfig({
  test: {
    environmentMatchGlobs: [["test/renderer/**", "happy-dom"]],
  },
});
