import { describe, expect, it, vi } from 'vitest'
import { getLeagues } from './api'

describe('API errors', () => {
  it('preserves the server error code and message for the UI', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify({
      error: { code: 'SAVE_INCOMPATIBLE', message: 'This save cannot be upgraded.' },
    }), { status: 409, headers: { 'Content-Type': 'application/json' } })))

    await expect(getLeagues()).rejects.toThrow('SAVE_INCOMPATIBLE: This save cannot be upgraded.')
    vi.unstubAllGlobals()
  })
})
