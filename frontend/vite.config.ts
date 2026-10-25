import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  // Parallel preview/test servers must not overwrite each other's optimized modules.
  cacheDir: process.env.CINEMA_VITE_CACHE_DIR || 'node_modules/.vite',
  plugins: [react()],
  // Keep the temporary Windows junction path used by scripts/vite.mjs.
  resolve: {
    preserveSymlinks: true,
  },
})
