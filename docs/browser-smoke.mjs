// Runs on the hosted Linux runner using Chrome already installed there.
import { chromium } from 'playwright-core'
import assert from 'node:assert/strict'
const browser = await chromium.launch({ channel: 'chrome' })
try {
  const page = await browser.newPage()
  const errors = []
  page.on('pageerror', (e) => errors.push(e.message))
  page.on('console', (m) => {
    if (m.type() === 'error') errors.push(m.text())
  })
  page.on('requestfailed', (r) => errors.push(r.url()))
  page.on('response', (r) => {
    if (r.status() >= 400) errors.push(r.url())
  })
  const checkWidth = async () => {
    assert.equal(await page.locator('h1').count(), 1)
    assert(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    )
  }
  const click = (name) =>
    page.getByRole('button', { name, exact: true }).first().click()
  const see = (text) => page.getByText(text, { exact: false }).first().waitFor()
  await page.goto('http://localhost:4173', { waitUntil: 'networkidle' })
  await checkWidth()
  await page.screenshot({ path: 'landing.png', fullPage: true })
  await page.setViewportSize({ width: 360, height: 800 })
  await checkWidth()
  await click('Try Live Demo')
  await see('Recent payments')
  await checkWidth()
  await see('Your accounts')
  await see('Valid')
  await page.screenshot({ path: 'mobile.png', fullPage: true })
  await click('Make transfer')
  await see('Fraud simulator')
  await checkWidth()
  await click('Send transfer')
  await see('Transfer receipt')
  await click('Replay Same Key')
  await see('No second debit')
  await click('New transfer')
  await click('Review')
  await click('Send transfer')
  await see('Awaiting admin review')
  await page.setViewportSize({ width: 1280, height: 900 })
  await page.screenshot({ path: 'transfer.png', fullPage: true })
  await click('Switch role')
  await see('ADMIN / SANDBOX')
  await see('Risk distribution')
  await see('Valid')
  await see('Lunch split')
  await page.screenshot({ path: 'dashboard.png', fullPage: true })
  await click('Review queue')
  await click('Approve & Settle')
  await click('Confirm decision')
  await see('Approved and settled')
  await click('Ledger')
  await see('Balanced')
  await click('Audit chain')
  await click('Verify Chain Integrity')
  await see('Chain valid')
  await click('Simulate DB Tamper')
  await see('Tamper detected')
  await click('Reset test')
  await see('Chain valid')
  assert.deepEqual(errors, [])
} finally {
  await browser.close()
}
