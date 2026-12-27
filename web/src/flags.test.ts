import { describe, expect, it } from 'vitest'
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
})
