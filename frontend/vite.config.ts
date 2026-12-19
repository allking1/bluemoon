import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

// Khi dev, mọi request /api đi qua proxy tới backend chạy trong container (dev/docker-compose.yml).
// Trình duyệt chỉ thấy một origin nên không cần CORS, và cookie refresh_token (SameSite=Lax) được gửi bình thường.
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const backendUrl = env.BACKEND_URL || 'http://127.0.0.1:8080'
  return {
    plugins: [react()],
    server: {
      port: 5173,
      strictPort: true,
      proxy: {
        '/api': { target: backendUrl },
      },
    },
  }
})
