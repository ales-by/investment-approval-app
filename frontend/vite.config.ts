import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      // Forward API calls to the Spring Boot backend during development
      '/api': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
    unstubGlobals: true,
    restoreMocks: true,
  },
})
