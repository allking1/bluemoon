// Nhãn và màu cho người dùng: khoản thu bị hủy hiện "Đã hủy" (không lộ mã VOID), tag thông báo có màu theo mức độ và loại.
import { expect, test } from '@playwright/test'
import { createIssuedInvoiceForResident, residentAccount, stamp, withApi } from './support/data'
import { login, USERS } from './support/session'

test.use({ locale: 'vi-VN' })

test('khoản thu đã hủy hiện "Đã hủy", không còn chữ VOID', async ({ page, baseURL }) => {
  const invoice = await createIssuedInvoiceForResident(baseURL!)
  const payment = await withApi(baseURL!, USERS.accountant, async (api) => {
    const recorded = await api.call<{ id: number; paymentNumber: string }>(
      'POST',
      '/payments',
      {
        payerName: 'Kiểm thử E2E',
        totalAmount: invoice.amount,
        paymentMethod: 'CASH',
        receivedAt: new Date().toISOString(),
        receipts: [{ purposeType: 'FEE', invoiceLineId: invoice.lineId, amount: invoice.amount }],
      },
      { 'Idempotency-Key': `e2e-${stamp()}` },
    )
    await api.call('POST', `/payments/${recorded.id}/void`, { reason: 'Kiểm thử E2E: nhập nhầm' })
    return recorded
  })

  await login(page, USERS.accountant)
  await page.goto(`/payments/${payment.id}`)
  await expect(page.locator('.bm-badge', { hasText: 'Đã hủy' }).first()).toBeVisible()
  await expect(page.locator('body')).not.toContainText('VOID')

  await page.goto('/payments')
  const row = page.locator('tbody tr', { hasText: payment.paymentNumber })
  if (await row.count()) await expect(row).toContainText('Đã hủy')
  await expect(page.locator('body')).not.toContainText('(VOID)')
})

test('thông báo khẩn hiện tag đỏ "Khẩn" và tag loại có màu riêng', async ({ page, baseURL }) => {
  const resident = await residentAccount(baseURL!)
  const title = `Cắt nước kiểm thử E2E ${stamp()}`
  await withApi(baseURL!, USERS.manager, (api) =>
    api.call('POST', '/notifications', {
      title,
      content: 'Thông báo do kiểm thử E2E tạo ra.',
      category: 'MAINTENANCE',
      priority: 'URGENT',
      targetType: 'SPECIFIC_ACCOUNTS',
      targetValues: [String(resident.accountId)],
      publishImmediately: true,
    }),
  )

  await login(page, USERS.resident)
  await page.goto('/notifications')
  const item = page.locator('article', { hasText: title })
  await expect(item).toBeVisible()
  const urgent = item.locator('.bm-badge--danger')
  await expect(urgent).toHaveText('Khẩn')
  await expect(item.locator('.bm-tag--maintenance')).toHaveText('Bảo trì')

  // Đỏ chỉ dành cho mức độ: tag loại không dùng màu cảnh báo.
  const urgentColor = await urgent.evaluate((el) => getComputedStyle(el).color)
  const tagColor = await item.locator('.bm-tag--maintenance').evaluate((el) => getComputedStyle(el).color)
  expect(tagColor).not.toBe(urgentColor)
})
