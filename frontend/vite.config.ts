/// <reference types="vitest/config" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// En développement, /api est relayé vers l'application Spring Boot (même origine que l'interface,
// comme derrière nginx en production) : aucun CORS à ouvrir côté serveur.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 3000,
    strictPort: true,
    proxy: { '/api': process.env.SENTINELLE_API ?? 'http://localhost:8080' },
  },
  preview: {
    port: 3000,
    strictPort: true,
    proxy: { '/api': process.env.SENTINELLE_API ?? 'http://localhost:8080' },
  },
  build: { sourcemap: false, chunkSizeWarningLimit: 900 },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
    css: { modules: { classNameStrategy: 'non-scoped' } },
    include: ['src/**/*.test.{ts,tsx}'],
  },
});
