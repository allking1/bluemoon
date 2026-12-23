// Thanh toán VietQR trọn luồng: cư dân báo đã chuyển khoản, kế toán duyệt, hai phía tự cập nhật.
// Cư dân và kế toán dùng hai trình duyệt riêng (hai context), như khi demo trên hai máy.
import { expect, test } from '@playwright/test'
import { createIssuedInvoiceForResident, stamp, withApi } from './support/data'
import { login, trackErrors, USERS } from './support/session'

test.use({ locale: 'vi-VN' })

test('cư dân báo chuyển khoản, kế toán duyệt, hóa đơn thành đã thu đủ ở cả hai phía', async ({ browser, baseURL }) => {
  const invoice = await createIssuedInvoiceForResident(baseURL!)
  const bankRef = `FT${stamp()}`

  // Context tự tạo không kế thừa `use` của cấu hình, nên truyền lại baseURL và ngôn ngữ.
  const options = { baseURL, locale: 'vi-VN', viewport: { width: 1440, height: 900 } }
  const residentContext = await browser.newContext(options)
  const accountantContext = await browser.newContext(options)
  const resident = await residentContext.newPage()
  const accountant = await accountantContext.newPage()
  const residentErrors = trackErrors(resident)
  const accountantErrors = trackErrors(accountant)

  // Cư dân mở hóa đơn, mở mã QR và báo đã chuyển khoản.
  await login(resident, USERS.resident)
  await resident.goto(`/my-invoices/${invoice.invoiceId}`)
  await resident.getByRole('button', { name: 'Thanh toán', exact: true }).click()
  const qrDialog = resident.getByRole('dialog')
  await expect(qrDialog.getByRole('heading', { name: /Mã VietQR thanh toán/ })).toBeVisible()
  await qrDialog.getByLabel('Mã giao dịch ngân hàng (tùy chọn)').fill(bankRef)
  await qrDialog.getByRole('button', { name: 'Tôi đã chuyển khoản' }).click()
  await expect(qrDialog.getByText('Đã gửi xác nhận tới kế toán.', { exact: false })).toBeVisible()
  // Hộp thoại có nút X (aria-label "Đóng") ở đầu và nút "Đóng" ở cuối; bấm nút cuối.
  await qrDialog.getByRole('button', { name: 'Đóng' }).last().click()
  await expect(resident.getByText('Vui lòng chờ kế toán đối chiếu và duyệt.', { exact: false })).toBeVisible()

  const request = await withApi(baseURL!, USERS.accountant, (api) =>
    api.call<{ referenceCode: string }>('GET', `/payment-requests/by-invoice/${invoice.invoiceId}`),
  )

  // Kế toán thấy cư dân đã báo chuyển khoản, rồi duyệt ở tab VietQR.
  await login(accountant, USERS.accountant)
  await accountant.goto(`/invoices/${invoice.invoiceId}`)
  await expect(accountant.getByText(`Cư dân đã báo chuyển khoản cho mã ${request.referenceCode}`)).toBeVisible()
  await accountant.getByRole('link', { name: 'Chuyển tới duyệt VietQR' }).click()
  const row = accountant.locator('tbody tr', { hasText: request.referenceCode })
  await row.getByRole('button', { name: 'Duyệt', exact: true }).click()
  const approveDialog = accountant.getByRole('dialog')
  await expect(approveDialog.getByLabel('Mã giao dịch ngân hàng (đối chiếu sao kê)')).toHaveValue(bankRef)
  await approveDialog.getByRole('button', { name: 'Xác nhận duyệt & ghi thu' }).click()
  await expect(approveDialog).toBeHidden()

  // Trang hóa đơn của kế toán: hết khung "đã báo chuyển khoản", hóa đơn đã thu đủ.
  await accountant.goto(`/invoices/${invoice.invoiceId}`)
  await expect(accountant.getByText('Đã thu đủ').first()).toBeVisible()
  await expect(accountant.getByText('Cư dân đã báo chuyển khoản', { exact: false })).toHaveCount(0)

  // Cư dân quay lại tab: tự tải lại, hết "đang chờ duyệt" và thấy đã thu đủ (không cần F5).
  await resident.bringToFront()
  await resident.waitForTimeout(5500)
  await resident.evaluate(() => window.dispatchEvent(new Event('focus')))
  await expect(resident.getByText('Vui lòng chờ kế toán đối chiếu và duyệt.', { exact: false })).toHaveCount(0)
  await expect(resident.getByText('Đã thu đủ').first()).toBeVisible()

  expect(residentErrors).toEqual([])
  expect(accountantErrors).toEqual([])
  await residentContext.close()
  await accountantContext.close()
})
