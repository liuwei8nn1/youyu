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
    port: 3000,
    proxy: {
      '/api': {
        // 网关对外入口是 9006（9000 是 basics 服务，见网关 application-dev.yml 注释）
        target: 'http://localhost:9006',
        changeOrigin: true
        // 注意：不需要 rewrite，因为网关已经配置了 StripPrefix
      }
    }
  }
})
