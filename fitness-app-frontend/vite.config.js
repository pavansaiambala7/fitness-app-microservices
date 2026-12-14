import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    // Pinned: the gateway's CORS allow-list names this origin, so letting Vite pick
    // another port would make every API call fail the browser's CORS check.
    port: 5173,
    strictPort: true,
  },
})
