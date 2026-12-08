import { expect, test } from '@playwright/test'

// Demo data (backend DemoData.java) is scripted, so these facts hold on every fresh start:
//   InventoryApiTest.lowStockAlert, search "filters by category" -> New (no Jira issue)
//   UserControllerTest.passwordReset -> Reopen? (QA-98 is Done)
//   CheckoutServiceTest.paymentDeclined, checkout "pays with card" -> Known (QA-131, QA-142)
//   SearchServiceTest.pagination, login "shows error for wrong password" -> Close? (pass, QA-120 / QA-77 open)

test.beforeEach(async ({ page }) => {
  await page.goto('/')
  await expect(page.getByTestId('kpi-pass-rate')).toBeVisible()
})

test('shows KPI tiles for the latest demo run', async ({ page }) => {
  await expect(page.getByRole('heading', { name: 'Nightly QA Dashboard' })).toBeVisible()
  await expect(page.getByTestId('demo-badge')).toBeVisible()
  await expect(page.getByTestId('build-info')).toContainText('#1030')
  await expect(page.getByTestId('kpi-pass-rate')).toContainText('%')
  await expect(page.getByTestId('kpi-untracked')).toContainText('2 new · 1 to reopen')
  await expect(page.getByTestId('kpi-close').locator('.value')).toHaveText('2')
  await expect(page.locator('canvas')).toHaveCount(2)
})

test('filters failures by category chip', async ({ page }) => {
  const rows = page.getByTestId('failure-row')
  const all = await rows.count()
  expect(all).toBeGreaterThanOrEqual(4)

  await page.getByTestId('chip-NEW').click()
  await expect(rows.first()).toContainText('InventoryApiTest.lowStockAlert')
  await expect(rows.first().locator('[data-category="NEW"]')).toBeVisible()
  for (const badge of await page.locator('[data-testid="failures-table"] [data-category]').all()) {
    await expect(badge).toHaveAttribute('data-category', 'NEW')
  }

  await page.getByTestId('chip-REOPEN').click()
  await expect(rows).toHaveCount(1)
  await expect(rows.first()).toContainText('UserControllerTest.passwordReset')
  await expect(rows.first()).toContainText('QA-98')

  await page.getByTestId('chip-ALL').click()
  await expect(rows).toHaveCount(all)
})

test('searches by Jira key and expands the error message', async ({ page }) => {
  await page.getByTestId('failure-search').fill('QA-142')
  const rows = page.getByTestId('failure-row')
  await expect(rows).toHaveCount(1)
  await expect(rows.first()).toContainText('pays with card')
  await expect(rows.first()).toContainText('Playwright')
  await expect(rows.first().getByRole('link', { name: 'QA-142' })).toHaveAttribute('href', 'https://jira.example.com/browse/QA-142')

  await expect(page.getByTestId('message')).toHaveCount(0)
  await rows.first().getByTestId('toggle-message').click()
  await expect(page.getByTestId('message')).toContainText("frameLocator('#card-frame')")

  await page.getByTestId('failure-search').fill('no-such-test')
  await expect(page.getByText('No failures match this filter.')).toBeVisible()
})

test('lists close candidates and flaky tests', async ({ page }) => {
  await expect(page.getByTestId('close-table')).toContainText('SearchServiceTest.pagination')
  await expect(page.getByTestId('close-table').getByRole('link', { name: 'QA-120' })).toBeVisible()
  await expect(page.getByTestId('close-table')).toContainText('shows error for wrong password [chromium]')
  await expect(page.getByTestId('flaky-table')).toContainText('filters by category [firefox]')
})

test('switches the range and the theme', async ({ page }) => {
  const summary = page.waitForResponse((r) => r.url().includes('/api/summary?days=14'))
  await page.getByTestId('range-14').click()
  expect((await (await summary).json()).history).toHaveLength(14)
  await expect(page.getByTestId('range-14')).toHaveAttribute('aria-pressed', 'true')

  const before = await page.evaluate(() => getComputedStyle(document.body).backgroundColor)
  await page.getByTestId('theme-toggle').click()
  await expect
    .poll(() => page.evaluate(() => getComputedStyle(document.body).backgroundColor))
    .not.toBe(before)

  await page.reload()
  await expect(page.getByTestId('range-14')).toHaveAttribute('aria-pressed', 'true')
})

test('Collect now adds the next nightly build', async ({ page }) => {
  await page.getByTestId('collect').click()
  await expect(page.getByTestId('notice')).toContainText('Collected build 1031')
  await expect(page.getByTestId('build-info')).toContainText('#1031')
})

test('has no console errors', async ({ page }) => {
  const errors = []
  page.on('console', (m) => m.type() === 'error' && errors.push(m.text()))
  page.on('pageerror', (e) => errors.push(e.message))
  await page.reload()
  await expect(page.getByTestId('kpi-pass-rate')).toBeVisible()
  await page.getByTestId('theme-toggle').click()
  await page.getByTestId('range-90').click()
  await expect(page.getByTestId('range-90')).toHaveAttribute('aria-pressed', 'true')
  expect(errors).toEqual([])
})
