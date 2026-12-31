import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

export default defineConfig({
  plugins: [react()],
  // dist keeps its .gitkeep, which go:embed needs before the first build.
  build: { target: "es2022", emptyOutDir: false },
  server: { proxy: { "/v1": "http://127.0.0.1:8077" } },
});
