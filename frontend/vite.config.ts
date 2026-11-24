import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    // O http-proxy do Vite repassa o corpo em streaming, então o SSE funciona sem ajustes.
    proxy: { '/api': 'http://localhost:8080' },
  },
})
