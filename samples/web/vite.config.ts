import { defineConfig } from "vite";

export default defineConfig({
  // The SDK is linked from ../../web, which has its own maplibre-gl for development: use one copy.
  resolve: { dedupe: ["maplibre-gl"] },
});
