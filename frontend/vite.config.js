import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  // CHANGED: forward /api calls to the Spring Boot backend so the browser never hits CORS
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
