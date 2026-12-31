import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

export default defineConfig({
  base: './',
  plugins: [
    react(),
    VitePWA({
      registerType: 'autoUpdate',
      includeAssets: [
        'icons/apple-touch-icon.png',
        'icons/icon-192.png',
        'icons/icon-512.png',
        'fonts/inter_regular.ttf',
        'fonts/inter_medium.ttf',
        'fonts/inter_semibold.ttf',
        'fonts/inter_bold.ttf',
        'audio/beatrice.mp3',
      ],
      workbox: {
        globPatterns: ['**/*.{js,css,html,ico,png,svg,ttf,mp3,webp,webmanifest}'],
        maximumFileSizeToCacheInBytes: 12 * 1024 * 1024,
        navigateFallback: './index.html',
      },
      manifest: {
        name: 'Norte Financeiro',
        short_name: 'Norte',
        description: 'Controle financeiro pessoal quinzenal e mensal, 100% offline e privado.',
        lang: 'pt-BR',
        start_url: './',
        scope: './',
        display: 'standalone',
        orientation: 'portrait',
        background_color: '#080D14',
        theme_color: '#080D14',
        categories: ['finance', 'productivity'],
        icons: [
          {
            src: './icons/icon-192.png',
            sizes: '192x192',
            type: 'image/png',
            purpose: 'any maskable',
          },
          {
            src: './icons/icon-512.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'any maskable',
          },
        ],
      },
    }),
  ],
});
