import { readFileSync } from "node:fs";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

const server = process.env.SERVER_URL ?? "http://localhost:8080";
const proxy = {
  "/api": { target: server },
  "/ws": { target: server, ws: true },
};

/** The headers the hosted site sends, so that browser journeys run under the same rules. */
function hostedHeaders(): Record<string, string> {
  const [, everywhere = ""] = readFileSync("public/_headers", "utf8").split(/^\/.*$/m);
  return Object.fromEntries(
    [...everywhere.matchAll(/^ {2}([\w-]+): (.+)$/gm)].map((match) => [match[1], match[2]]),
  );
}

export default defineConfig({
  plugins: [react()],
  build: { assetsInlineLimit: 0 },
  server: { port: 5173, strictPort: true, proxy, fs: { allow: [".."] } },
  preview: { port: 5173, strictPort: true, proxy, headers: hostedHeaders() },
  test: { include: ["src/**/*.test.{ts,tsx}"] },
});
