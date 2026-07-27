import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// L3: 代理目标可通过环境变量 VITE_API_TARGET 配置，便于不同部署环境
export default defineConfig({
  plugins: [vue()],
  server: {
    port: 3000,
    proxy: {
      '/api': {
        target: process.env.VITE_API_TARGET || 'http://localhost:8080',
        changeOrigin: true
      }
    }
  }
})