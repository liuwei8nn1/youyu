import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import path from 'path'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src')
    }
  },
  server: {
    port: 3100,
    proxy: {
      // 网关对外入口 9006，网关已 StripPrefix，前端直接按 /api/... 调用
      '/api': {
        target: 'http://localhost:9006',
        changeOrigin: true
      }
    }
  }
})
