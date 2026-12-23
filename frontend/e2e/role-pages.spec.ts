// Mở mọi mục trong menu của từng vai trò (và trang chi tiết đầu tiên nếu có): không lỗi JavaScript, không lỗi API.
// Danh sách mục lấy từ chính menu, nên thêm màn hình mới vào menu là được kiểm tra luôn.
import { expect, test } from '@playwright/test'
import { login, trackErrors, USERS } from './support/session'

test.use({ locale: 'vi-VN' })

for (const username of [USERS.admin, USERS.manager, USERS.accountant, USERS.resident]) {
  test(`${username}: mở mọi màn hình trong menu không có lỗi`, async ({ page }) => {
    const errors = trackErrors(page)
    await login(page, username)
    await expect(page.locator('.bm-sidebar a.bm-nav-link').first()).toBeVisible()
    const links = await page.locator('.bm-sidebar a.bm-nav-link').evaluateAll((items) =>
      items.map((item) => item.getAttribute('href')).filter((href): href is string => Boolean(href)),
    )
    expect(links.length).toBeGreaterThan(2)

    const visited: string[] = []
    for (const href of links) {
      const before = errors.length
      await page.goto(href)
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
      await expect(page.locator('.bm-page-loading, [aria-busy="true"]')).toHaveCount(0, { timeout: 10_000 })
      visited.push(href)

      const detail = page.locator('tbody tr a[href^="/"]').first()
      if (await detail.count()) {
        const target = await detail.getAttribute('href')
        await detail.click()
        await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
        visited.push(`${href} → ${target}`)
      }
      expect(errors.slice(before), `lỗi khi mở ${href}`).toEqual([])
    }
    expect(page.url()).not.toContain('/login')
    test.info().annotations.push({ type: 'đã mở', description: visited.join(', ') })
  })
}
