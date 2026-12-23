// Đăng nhập, đăng xuất và gọi API theo tài khoản dev (frontend/dev/seed-dev-accounts.sh).
// Mật khẩu lấy từ biến môi trường, không ghi cứng trong test.
// Mỗi lần chạy cả bộ đăng nhập khoảng 25 lần; backend giới hạn 60 lần/phút mỗi IP, nên chạy lại cách nhau hơn một phút.
import { expect, request, type APIRequestContext, type Page } from '@playwright/test'

export const USERS = {
  admin: 'dev_admin',
  manager: 'dev_manager',
  accountant: 'dev_accountant',
  resident: 'dev_resident',
} as const

export function password(): string {
  const value = process.env.E2E_PASSWORD ?? process.env.DEV_SEED_PASSWORD
  if (!value) {
    throw new Error('Đặt DEV_SEED_PASSWORD (hoặc E2E_PASSWORD) bằng mật khẩu tài khoản dev trong frontend/dev/.env')
  }
  return value
}

export async function login(page: Page, username: string) {
  await page.goto('/login')
  await page.getByLabel('Tên đăng nhập').fill(username)
  await page.getByLabel('Mật khẩu').fill(password())
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await page.waitForURL((url) => !url.pathname.startsWith('/login'))
}

export async function logout(page: Page) {
  await page.locator('.bm-account__trigger').click()
  await page.locator('.bm-account__panel').getByRole('button', { name: 'Đăng xuất' }).click()
  await page.waitForURL(/\/login$/)
}

/** Lỗi JavaScript và lỗi API (>= 400) trên trang; bỏ qua lần thử refresh 401 lúc chưa đăng nhập. */
export function trackErrors(page: Page): string[] {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(`JS: ${error.message}`))
  page.on('response', (response) => {
    const url = new URL(response.url())
    if (!url.pathname.startsWith('/api/') || response.status() < 400) return
    if (url.pathname === '/api/v1/auth/refresh' && response.status() === 401) return
    errors.push(`${response.status()} ${response.request().method()} ${url.pathname}`)
  })
  return errors
}

export type Api = {
  call: <T = unknown>(method: string, path: string, data?: unknown, headers?: Record<string, string>) => Promise<T>
  dispose: () => Promise<void>
}

/** Client API đăng nhập bằng một tài khoản dev, dùng để dựng dữ liệu cho test. */
export async function apiAs(baseURL: string, username: string): Promise<Api> {
  const context: APIRequestContext = await request.newContext({ baseURL })
  const response = await context.post('/api/v1/auth/login', { data: { username, password: password() } })
  expect(response.ok(), `đăng nhập API bằng ${username}`).toBeTruthy()
  const { accessToken } = (await response.json()) as { accessToken: string }
  return {
    async call(method, path, data, headers) {
      const res = await context.fetch(`/api/v1${path}`, {
        method,
        data,
        headers: { Authorization: `Bearer ${accessToken}`, ...headers },
      })
      const text = await res.text()
      if (!res.ok()) throw new Error(`${method} ${path} → ${res.status()} ${text}`)
      return (text ? JSON.parse(text) : undefined) as never
    },
    dispose: () => context.dispose(),
  }
}
