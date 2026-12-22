import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

const server = process.env.SERVER_URL ?? "http://localhost:8080";
const proxy = {
  "/api": { target: server },
  "/ws": { target: server, ws: true },
};

export default defineConfig({
  plugins: [react()],
  server: { port: 5173, strictPort: true, proxy, fs: { allow: [".."] } },
  preview: { port: 5173, strictPort: true, proxy },
  test: { include: ["src/**/*.test.{ts,tsx}"] },
});
