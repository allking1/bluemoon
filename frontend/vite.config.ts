import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'
import { mockApi, parseMockModules } from './dev/mock/plugin.ts'

// Khi dev, mọi request /api đi qua proxy tới backend chạy trong container (dev/docker-compose.yml).
// Trình duyệt chỉ thấy một origin nên không cần CORS, và cookie refresh_token (SameSite=Lax) được gửi bình thường.
// Các module backend chưa merge vào main được trả lời bởi mock trong dev server (dev/mock, biến MOCK_MODULES).
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const backendUrl = env.BACKEND_URL || 'http://127.0.0.1:8080'
  return {
    plugins: [react(), mockApi({ modules: parseMockModules(env.MOCK_MODULES), backendUrl })],
    server: {
      port: 5173,
      strictPort: true,
      proxy: {
        '/api': { target: backendUrl },
      },
    },
  }
})
