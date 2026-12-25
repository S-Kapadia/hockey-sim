import { expect, test } from '@playwright/test'

test('create a league, simulate a week, and open a game summary', async ({ page }) => {
  const leagueName = `Smoke_${Date.now()}`
  await page.goto('/')
  await page.getByLabel('League name').fill(leagueName)
  await page.getByLabel('Seed').fill('654321')
  await page.getByRole('button', { name: 'Create league' }).click()
  await expect(page.getByRole('heading', { level: 1, name: leagueName })).toBeVisible({ timeout: 120_000 })

  let openedSummary = false
  for (let attempt = 0; attempt < 4 && !openedSummary; attempt++) {
    await page.getByRole('button', { name: 'Sim week' }).click()
    await expect.poll(async () => page.locator('.sim-status strong').innerText(), { timeout: 240_000 })
      .not.toBe('Simulation running')
    await page.getByRole('button', { name: 'Schedule' }).click()
    const score = page.locator('.table-wrap tbody tr td:nth-child(3) button').first()
    if (await score.count()) {
      await score.click()
      await expect(page.getByRole('heading', { name: 'Scoring summary' })).toBeVisible()
      await expect(page.getByRole('heading', { name: 'Three Stars' })).toBeVisible()
      openedSummary = true
    }
  }
  expect(openedSummary).toBe(true)
})
