import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  // The translations in ../i18n are shared with the Android app.
  server: { port: 5173, strictPort: true, fs: { allow: ['..'] } },
  build: {
    chunkSizeWarningLimit: 800,
    rollupOptions: {
      output: {
        // Firebase is large and rarely changes: keep it in its own cached file.
        manualChunks: (id) => (id.includes('node_modules/firebase') || id.includes('node_modules/@firebase') ? 'firebase' : undefined),
      },
    },
  },
})
