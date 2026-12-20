import { mkdirSync } from 'node:fs'
import { join } from 'node:path'
import { expect, test, type Page } from '@playwright/test'

const SCREENSHOT_DIR = process.env.E2E_SCREENSHOT_DIR
const MANAGER_USERNAME = process.env.E2E_USERNAME ?? 'dev_manager'
const MANAGER_PASSWORD = process.env.E2E_PASSWORD ?? process.env.DEV_SEED_PASSWORD ?? 'Dev@123456'

async function maybeShot(page: Page, filename: string, fullPage = true) {
  if (!SCREENSHOT_DIR) return
  mkdirSync(SCREENSHOT_DIR, { recursive: true })
  await page.screenshot({ path: join(SCREENSHOT_DIR, filename), fullPage })
}

function trackErrors(page: Page) {
  const errors: string[] = []
  page.on('console', (msg) => {
    if (msg.type() === 'error') {
      const text = msg.text()
      // Initial silent POST /api/v1/auth/refresh probe legitimately returns 401 before login
      const locUrl = msg.location().url ?? ''
      if (text.includes('status of 401') && locUrl.includes('/api/v1/auth/refresh')) {
        return
      }
      errors.push(`console.error: ${text}${locUrl ? ` (${locUrl})` : ''}`)
    }
  })
  page.on('pageerror', (err) => {
    errors.push(`pageerror: ${err.message}`)
  })
  return errors
}

test('defaults to classic C3 theme, toggles cleanly to Noel with snowfall overlay and persists on reload', async ({
  page,
}) => {
  const errors = trackErrors(page)

  await page.goto('/login')
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'default')
  await expect(page.getByTestId('snowfall-canvas')).toHaveCount(0)
  await expect(page.getByTestId('noel-decorations')).toHaveCount(0)
  await maybeShot(page, '02-login-classic-desktop.png')

  const toggle = page.getByTestId('theme-toggle')
  await expect(toggle).toHaveAttribute('aria-pressed', 'false')
  await toggle.click()

  await expect(page.locator('html')).toHaveAttribute('data-theme', 'noel')
  const canvas = page.getByTestId('snowfall-canvas')
  await expect(canvas).toBeVisible()
  await expect(canvas).toHaveCSS('pointer-events', 'none')
  await expect(canvas).toHaveAttribute('data-reduced-motion', 'false')

  const desktopGifts = Number(await canvas.getAttribute('data-gift-count'))
  const desktopParticles = Number(await canvas.getAttribute('data-particle-count'))
  expect(desktopGifts).toBeGreaterThan(0)
  expect(desktopParticles).toBeGreaterThanOrEqual(100)

  const decor = page.getByTestId('noel-decorations')
  await expect(decor).toBeVisible()
  await expect(decor).toHaveCSS('pointer-events', 'none')

  // Let a few frames render so snowfall is clearly visible in screenshots
  await page.waitForTimeout(450)
  await maybeShot(page, '01-login-noel-desktop.png')

  // Ensure clicking inputs behind snowfall overlay works unobstructed
  await page.locator('#login-username').click()
  await page.locator('#login-username').fill('check-input')
  await expect(page.locator('#login-username')).toHaveValue('check-input')

  // Persistence across reload (stays on Noel once opted in)
  await page.reload()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'noel')
  await expect(page.getByTestId('snowfall-canvas')).toBeVisible()
  await expect(page.getByTestId('noel-decorations')).toBeVisible()

  // Toggle back to classic default
  await page.getByTestId('theme-toggle').click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'default')
  await expect(page.getByTestId('snowfall-canvas')).toHaveCount(0)
  await expect(page.getByTestId('noel-decorations')).toHaveCount(0)
  await expect(page.getByTestId('theme-toggle')).toHaveAttribute('aria-pressed', 'false')

  // Toggle back to Noel and confirm gift box colors remain vibrant (not rendered black)
  await page.getByTestId('theme-toggle').click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'noel')
  const reenabledCanvas = page.getByTestId('snowfall-canvas')
  await expect(reenabledCanvas).toBeVisible()
  await expect(page.getByTestId('noel-decorations')).toBeVisible()
  await page.waitForTimeout(300)

  const reenabledGifts = Number(await reenabledCanvas.getAttribute('data-gift-count'))
  const reenabledParticles = Number(await reenabledCanvas.getAttribute('data-particle-count'))
  expect(reenabledGifts).toBeGreaterThan(0)
  expect(reenabledParticles).toBeGreaterThanOrEqual(100)

  const colorCheck = await page.evaluate(() => {
    const styles = getComputedStyle(document.documentElement)
    const tokens = {
      berry: styles.getPropertyValue('--bm-noel-berry').trim(),
      pine: styles.getPropertyValue('--bm-noel-pine').trim(),
      gold: styles.getPropertyValue('--bm-noel-gold').trim(),
    }
    const canvasEl = document.querySelector('[data-testid="snowfall-canvas"]') as HTMLCanvasElement | null
    let saturatedPixels = 0
    let opaqueDarkPixels = 0
    if (canvasEl) {
      const ctx = canvasEl.getContext('2d')
      if (ctx) {
        const data = ctx.getImageData(0, 0, canvasEl.width, canvasEl.height).data
        for (let i = 0; i < data.length; i += 4) {
          const r = data[i]
          const g = data[i + 1]
          const b = data[i + 2]
          const a = data[i + 3]
          if (a < 180) continue
          const max = Math.max(r, g, b)
          const min = Math.min(r, g, b)
          if (max - min >= 40) saturatedPixels++
          if (r < 25 && g < 25 && b < 25) opaqueDarkPixels++
        }
      }
    }
    return { tokens, saturatedPixels, opaqueDarkPixels }
  })

  expect(colorCheck.tokens.berry).not.toBe('')
  expect(colorCheck.tokens.pine).not.toBe('')
  expect(colorCheck.tokens.gold).not.toBe('')
  expect(colorCheck.saturatedPixels).toBeGreaterThan(0)
  expect(colorCheck.opaqueDarkPixels).toBe(0)

  expect(errors, `Unexpected runtime errors:\n${errors.join('\n')}`).toEqual([])
})

test('logs in as dev_manager and verifies Noel theme across core pages on desktop and mobile', async ({
  page,
}) => {
  const errors = trackErrors(page)

  await page.goto('/login')
  await page.getByTestId('theme-toggle').click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'noel')
  await page.locator('#login-username').fill(MANAGER_USERNAME)
  await page.locator('#login-password').fill(MANAGER_PASSWORD)
  await page.locator('form button[type="submit"]').click()

  await expect(page).not.toHaveURL(/\/login/)
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'noel')
  await expect(page.getByTestId('snowfall-canvas')).toBeVisible()
  await expect(page.getByTestId('snowfall-canvas')).toHaveCSS('pointer-events', 'none')
  await expect(page.getByTestId('noel-decorations')).toBeVisible()
  await expect(page.getByTestId('noel-decorations')).toHaveCSS('pointer-events', 'none')
  await page.waitForTimeout(450)
  await maybeShot(page, '03-overview-noel-desktop.png')

  await page.goto('/invoices')
  await expect(page.locator('h1')).toBeVisible()
  await expect(page.getByTestId('noel-decorations')).toBeVisible()
  await page.waitForTimeout(450)
  await maybeShot(page, '04-invoices-noel-desktop.png')

  await page.goto('/fee-types')
  await expect(page.locator('h1')).toBeVisible()
  await page.waitForTimeout(450)
  await maybeShot(page, '05-fee-types-noel-desktop.png')

  await page.goto('/payments')
  await expect(page.locator('h1')).toBeVisible()
  await page.goto('/notifications')
  await expect(page.locator('h1')).toBeVisible()

  // Mobile viewport check (viewport screenshot reflects fixed floating chat button accurately)
  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto('/')
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'noel')
  const mobileCanvas = page.getByTestId('snowfall-canvas')
  await expect(mobileCanvas).toBeVisible()
  const mobileGifts = Number(await mobileCanvas.getAttribute('data-gift-count'))
  const mobileParticles = Number(await mobileCanvas.getAttribute('data-particle-count'))
  expect(mobileGifts).toBeGreaterThan(0)
  expect(mobileParticles).toBeGreaterThanOrEqual(50)
  await expect(page.getByTestId('noel-decorations')).toBeVisible()
  await page.waitForTimeout(450)
  await maybeShot(page, '06-overview-noel-mobile.png', false)

  expect(errors, `Unexpected runtime errors:\n${errors.join('\n')}`).toEqual([])
})

test('respects prefers-reduced-motion', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.goto('/login')
  await page.getByTestId('theme-toggle').click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'noel')
  const canvas = page.getByTestId('snowfall-canvas')
  await expect(canvas).toBeVisible()
  await expect(canvas).toHaveAttribute('data-reduced-motion', 'true')
})
