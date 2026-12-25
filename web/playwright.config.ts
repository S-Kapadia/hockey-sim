import { defineConfig, devices } from '@playwright/test'
import { tmpdir } from 'node:os'
import { resolve } from 'node:path'

const windows = process.platform === 'win32'
const engineDirectory = '../engine'
const e2eSavesDirectory = resolve(tmpdir(), `hockey-sim-a1-e2e-${process.pid}`)
process.env.HOCKEYSIM_SAVES_DIRECTORY = e2eSavesDirectory
const runCommand = windows
  ? 'powershell -NoProfile -Command "$env:GRADLE_USER_HOME = \'.gradle\'; .\\gradlew.bat :api:runLocal --no-daemon"'
  : 'GRADLE_USER_HOME=.gradle ./gradlew :api:runLocal --no-daemon'

export default defineConfig({
  testDir: './e2e',
  timeout: 360_000,
  expect: { timeout: 20_000 },
  fullyParallel: false,
  workers: 1,
  reporter: 'list',
  use: { ...devices['Desktop Chrome'], baseURL: 'http://127.0.0.1:8080' },
  webServer: {
    command: runCommand,
    cwd: engineDirectory,
    env: { HOCKEYSIM_SAVES_DIRECTORY: e2eSavesDirectory },
    url: 'http://127.0.0.1:8080/api/v1/leagues',
    timeout: 180_000,
    reuseExistingServer: false,
  },
})
