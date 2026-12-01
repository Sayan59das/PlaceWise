import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  publicDir: 'public',
  server: {
    proxy: { '/api': 'http://localhost:8080' },
  },
  build: {
    // Stable, lower-case paths fit the Java server's static-file allowlist.
    rollupOptions: {
      output: {
        entryFileNames: 'js/app.js',
        chunkFileNames: 'js/chunk-[hash].js',
        assetFileNames: (asset) => asset.names?.some(name => name.endsWith('.css'))
          ? 'style.css' : 'assets/[name][extname]',
      },
    },
  },
});
