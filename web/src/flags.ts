export const flagCodeByNationality: Record<string, string> = {
  AUS: 'au', AUT: 'at', BEL: 'be', BLR: 'by', BGR: 'bg', CAN: 'ca', CHE: 'ch', CZE: 'cz',
  DEU: 'de', DNK: 'dk', EST: 'ee', FIN: 'fi', FRA: 'fr', GBR: 'gb', ITA: 'it', KAZ: 'kz',
  LVA: 'lv', NLD: 'nl', NOR: 'no', POL: 'pl', RUS: 'ru', SVK: 'sk', SVN: 'si', SWE: 'se',
  UKR: 'ua', USA: 'us', UZB: 'uz', ZAF: 'za',
}

export function countryFlagCode(nationality: string | null | undefined): string | null {
  return nationality ? flagCodeByNationality[nationality.toUpperCase()] ?? null : null
}
