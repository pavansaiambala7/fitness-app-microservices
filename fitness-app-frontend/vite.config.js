import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    // Pinned: the Keycloak redirect URI and the gateway CORS allow-list both name
    // this port, so letting Vite pick another one silently breaks login.
    port: 5173,
    strictPort: true,
  },
})
