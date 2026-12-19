import { defineConfig } from "vite";

// aio-client lives next to the plugin (../aio-client), outside this folder.
export default defineConfig({ server: { fs: { allow: [".."] } } });
