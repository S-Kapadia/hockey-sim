import { expect, test } from '@playwright/test'

test('fresh and full-season stats APIs work, then open and sort the stats page', async ({ page }) => {
  test.setTimeout(600_000)
  const browserErrors: string[] = []
  page.on('console', message => { if (message.type() === 'error') browserErrors.push(message.text()) })
  page.on('pageerror', error => browserErrors.push(error.message))
  const leagueName = `Smoke_${Date.now()}`
  await page.goto('/')
  await page.getByLabel('League name').fill(leagueName)
  await page.getByLabel('Seed').fill('654321')
  await page.getByRole('button', { name: 'Create league' }).click()
  await expect(page.getByRole('heading', { level: 1, name: leagueName })).toBeVisible({ timeout: 120_000 })

  const freshStats = await page.request.get(`/api/v1/leagues/${leagueName}/stats`)
  const freshStatsBody = await freshStats.json()
  expect(freshStats.ok(), JSON.stringify(freshStatsBody)).toBe(true)
  expect(freshStatsBody.skaters).toHaveLength(0)

  await page.getByRole('button', { name: 'To regular-season end' }).click()
  await expect.poll(async () => {
    const response = await page.request.get(`/api/v1/leagues/${leagueName}/simulation`)
    return (await response.json()).state
  }, { timeout: 540_000 }).toBe('SUCCEEDED')

  const fullStatsResponse = await page.request.get(`/api/v1/leagues/${leagueName}/stats`)
  expect(fullStatsResponse.ok()).toBe(true)
  const fullStats = await fullStatsResponse.json()
  expect(fullStats.skaters.length).toBeGreaterThan(0)
  expect(fullStats.goalies.length).toBeGreaterThan(0)
  expect(fullStats.teams).toHaveLength(32)
  const playerResponse = await page.request.get(`/api/v1/leagues/${leagueName}/players/${fullStats.skaters[0].playerId}`)
  expect(playerResponse.ok()).toBe(true)
  expect((await playerResponse.json()).seasonStats.length).toBeGreaterThan(0)

  await page.getByRole('button', { name: 'Stats' }).click()
  await expect(page.getByRole('heading', { name: 'Season statistics' })).toBeVisible()
  const goals = page.locator('.stats-page table').first().locator('tbody tr td:nth-child(5)')
  await page.getByRole('button', { name: 'G', exact: true }).click()
  const sortedValues = await goals.allTextContents()
  const numericGoals = sortedValues.map(Number)
  const ascending = [...numericGoals].sort((a, b) => a - b)
  expect(numericGoals === ascending || numericGoals.every((value, index) => value === ascending[ascending.length - 1 - index])).toBe(true)
  expect(browserErrors).toEqual([])
})
