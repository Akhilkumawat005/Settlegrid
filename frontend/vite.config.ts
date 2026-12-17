import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 3000,
    proxy: {
      '/api/v1/auth': 'http://localhost:8081',
      '/api/v1/payments': 'http://localhost:8081',
      '/api/v1/sagas': 'http://localhost:8081',
      '/api/v1/triage': 'http://localhost:8081',
      '/api/v1/accounts': 'http://localhost:8082',
      '/api/v1/ledger': 'http://localhost:8082',
      '/api/v1/reconciliation': 'http://localhost:8082',
      '/api/v1/audit': 'http://localhost:8082',
      '/api/v1/netting': 'http://localhost:8083',
      '/api/v1/clearing': 'http://localhost:8083',
      '/api/v1/chaos': 'http://localhost:8083',
      '/api/v1/webhooks': 'http://localhost:8083',
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/testSetup.ts'],
  },
});
