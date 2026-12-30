import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    host: '127.0.0.1',
    port: 5173,
    strictPort: false,
  },
  build: {
    chunkSizeWarningLimit: 600,
    rollupOptions: {
      output: {
        manualChunks(id: string) {
          const norm = id.replace(/\\/g, '/');
          if (
            norm.includes('/node_modules/react-dom/') ||
            norm.includes('/node_modules/react/') ||
            norm.includes('/node_modules/scheduler/')
          ) {
            return 'react-vendor';
          }
          if (norm.includes('/node_modules/@supabase/')) {
            return 'supabase';
          }
          if (
            norm.includes('/node_modules/@phosphor-icons/') ||
            norm.includes('/node_modules/lucide-react/')
          ) {
            return 'icons';
          }
          return undefined;
        },
      },
    },
  },
});
