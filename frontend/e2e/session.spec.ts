// Đổi tài khoản trên cùng một máy (demo một máy): không được giữ dữ liệu hay trang của tài khoản trước.
import { expect, test } from '@playwright/test'
import { login, logout, trackErrors, USERS } from './support/session'

test.use({ locale: 'vi-VN' })

test('đăng xuất tải lại trang và tài khoản mới luôn vào trang tổng quan của mình', async ({ page }) => {
  const errors = trackErrors(page)
  await login(page, USERS.resident)
  await page.goto('/my-invoices')
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()

  // Đánh dấu bộ nhớ trang: nếu đăng xuất chỉ đổi state mà không tải lại, dấu này còn nguyên.
  await page.evaluate(() => Object.assign(window, { __e2eMarker: true }))
  await logout(page)
  expect(await page.evaluate(() => '__e2eMarker' in window)).toBe(false)
  await expect(page.getByText('Bạn đã đăng xuất.')).toBeVisible()

  await login(page, USERS.accountant)
  await expect(page).toHaveURL(/\/$/)
  await expect(page.getByRole('heading', { name: /Dev Kế toán/ })).toBeVisible()
  expect(errors).toEqual([])
})

test('tab khác tự theo phiên mới khi một tab đăng xuất rồi đăng nhập tài khoản khác', async ({ context }) => {
  const first = await context.newPage()
  const second = await context.newPage()
  await login(first, USERS.accountant)
  await first.goto('/payments')
  await second.goto('/')
  await expect(second.locator('.bm-account__trigger')).toBeVisible()

  await logout(second)
  await expect(first).toHaveURL(/\/login$/)

  await login(second, USERS.manager)
  await expect(first).toHaveURL(/\/$/)
  await expect(first.getByRole('heading', { name: /Dev Ban quản lý/ })).toBeVisible()
})

test('quay lại tab thì tải lại dữ liệu, nhưng không quá một lần mỗi 5 giây', async ({ page }) => {
  await login(page, USERS.accountant)
  // Chờ danh sách tải xong (không cần có dữ liệu, chạy được cả trên DB mới).
  await Promise.all([
    page.waitForResponse((res) => new URL(res.url()).pathname === '/api/v1/payments'),
    page.goto('/payments'),
  ])
  await page.waitForTimeout(5500)

  let calls = 0
  page.on('request', (req) => {
    if (new URL(req.url()).pathname === '/api/v1/payments') calls += 1
  })
  await page.evaluate(() => window.dispatchEvent(new Event('focus')))
  await expect.poll(() => calls).toBe(1)

  await page.evaluate(() => window.dispatchEvent(new Event('focus')))
  await page.waitForTimeout(800)
  expect(calls).toBe(1)
})
