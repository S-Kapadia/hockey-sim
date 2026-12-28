import { describe, expect, it } from 'vitest'
import { existsSync, readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { countryFlagCode } from './flags'

describe('country flag mapping', () => {
  it('maps saved three-letter nationality codes to ISO flag codes', () => {
    expect(countryFlagCode('CAN')).toBe('ca')
    expect(countryFlagCode('USA')).toBe('us')
    expect(countryFlagCode('SWE')).toBe('se')
  })

  it('returns no code for missing or unknown nationalities', () => {
    expect(countryFlagCode('???')).toBeNull()
    expect(countryFlagCode(undefined)).toBeNull()
  })

  it('maps every nationality in the fitted generated league distribution to a bundled real SVG', () => {
    const demographicsPath = resolve(process.cwd(), '../params/fitted/demographics.json')
    const demographics = JSON.parse(readFileSync(demographicsPath, 'utf8')) as {
      nationality_share: Record<string, unknown>
    }
    const unmapped = Object.keys(demographics.nationality_share).filter(code => !countryFlagCode(code))
    expect(unmapped).toEqual([])
    for (const nationality of Object.keys(demographics.nationality_share)) {
      const flag = countryFlagCode(nationality)!
      expect(existsSync(resolve(process.cwd(), `node_modules/flag-icons/flags/4x3/${flag}.svg`)), nationality).toBe(true)
    }
  })
})
