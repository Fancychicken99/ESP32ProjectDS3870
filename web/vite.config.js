import { fileURLToPath } from "node:url";
import { defineConfig, searchForWorkspaceRoot } from "vite";

const webRoot = fileURLToPath(new URL(".", import.meta.url));
const sampleDirectory = fileURLToPath(new URL("../docs/examples", import.meta.url));

export default defineConfig({
  base: "./",
  server: {
    fs: {
      allow: [searchForWorkspaceRoot(webRoot), sampleDirectory],
    },
  },
});
