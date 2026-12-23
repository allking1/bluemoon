import { defineConfig, devices } from '@playwright/test'

export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  // Chạy lần lượt: các test cùng đăng nhập/đăng xuất tài khoản dev, chạy song song dễ đè phiên của nhau
  // (và backend hiện trả 500 khi đăng nhập trùng lúc đăng xuất cùng tài khoản).
  workers: 1,
  retries: 0,
  reporter: [['list']],
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:5173',
    viewport: { width: 1440, height: 900 },
    trace: 'retain-on-failure',
  },
  projects: [
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] },
    },
  ],
})
