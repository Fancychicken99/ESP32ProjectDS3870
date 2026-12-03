import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { parseEnv } from "node:util";
import { defineConfig, searchForWorkspaceRoot } from "vite";

const webRoot = fileURLToPath(new URL(".", import.meta.url));
const sampleDirectory = fileURLToPath(new URL("../docs/examples", import.meta.url));

export default defineConfig({
  base: "./",
  plugins: [{
    name: "local-reading-totals",
    configureServer(server) {
      server.middlewares.use("/api/v1/reading-totals", async (request, response) => {
        response.setHeader("Cache-Control", "no-store");
        if (request.method !== "GET" ||
            !["127.0.0.1", "::1", "::ffff:127.0.0.1"].includes(request.socket.remoteAddress)) {
          response.statusCode = 404;
          response.end();
          return;
        }
        try {
          const { DEV_TOKEN } = parseEnv(readFileSync(new URL("../api/.env", import.meta.url), "utf8"));
          if (!DEV_TOKEN) throw new Error("Missing local API token");
          const upstream = await fetch("http://127.0.0.1:8787/api/v1/reading-totals", {
            headers: { Authorization: `Bearer ${DEV_TOKEN}` },
            signal: AbortSignal.timeout(3000),
          });
          if (!upstream.ok) throw new Error("Local API unavailable");
          response.setHeader("Content-Type", "application/json");
          response.end(await upstream.text());
        } catch {
          response.statusCode = 503;
          response.end();
        }
      });
    },
  }],
  server: {
    fs: {
      allow: [searchForWorkspaceRoot(webRoot), sampleDirectory],
    },
  },
});
