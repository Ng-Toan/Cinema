import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  // Keep the temporary Windows junction path used by scripts/vite.mjs.
  resolve: {
    preserveSymlinks: true,
  },
})
