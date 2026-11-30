import { fileURLToPath, URL } from 'node:url'

import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

const apiTarget = process.env.PIXROOM_API_TARGET || 'http://127.0.0.1:8080'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: apiTarget,
        changeOrigin: false,
      },
      '/media': {
        target: apiTarget,
        changeOrigin: false,
      },
    },
  },
  // `vite preview` 默认不继承 server.proxy，这里显式配置，方便用生产构建做视觉验收。
  preview: {
    proxy: {
      '/api': {
        target: apiTarget,
        changeOrigin: false,
      },
      '/media': {
        target: apiTarget,
        changeOrigin: false,
      },
    },
  },
})
