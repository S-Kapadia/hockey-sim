import { countryFlagCode } from './flags'

// Small bundled SVG flag glyphs for the league's known nationalities. The ISO
// code remains in the accessible label; unknown values get a neutral badge.
const colors: Record<string, [string, string, string]> = {
  ca: ['#d52b1e', '#ffffff', '#d52b1e'], us: ['#b22234', '#ffffff', '#3c3b6e'],
  se: ['#006aa7', '#fecc00', '#006aa7'], fi: ['#ffffff', '#003580', '#ffffff'],
  cz: ['#ffffff', '#d7141a', '#11457e'], sk: ['#ffffff', '#0b4ea2', '#ee1c25'],
  ru: ['#ffffff', '#0039a6', '#d52b1e'], fr: ['#0055a4', '#ffffff', '#ef4135'],
  de: ['#111111', '#dd0000', '#ffce00'], nl: ['#ae1c28', '#ffffff', '#21468b'],
  it: ['#009246', '#ffffff', '#ce2b37'], pl: ['#ffffff', '#dc143c', '#ffffff'],
  ua: ['#0057b7', '#ffd700', '#ffd700'], lv: ['#9e3039', '#ffffff', '#9e3039'],
  ch: ['#d52b1e', '#ffffff', '#d52b1e'], no: ['#ba0c2f', '#ffffff', '#00205b'],
  dk: ['#c8102e', '#ffffff', '#c8102e'], gb: ['#012169', '#ffffff', '#c8102e'],
}

export function CountryFlag({ nationality }: { nationality?: string | null }) {
  const code = countryFlagCode(nationality)
  if (!code) return <span className="country-flag country-flag-unknown" aria-hidden="true">?</span>
  const stripe = colors[code] ?? ['#3f6f80', '#f2f4f3', '#8aa3ad']
  return <svg className="country-flag" viewBox="0 0 24 16" aria-hidden="true">
    <rect width="24" height="16" fill={stripe[0]} />
    <rect y="5.34" width="24" height="5.33" fill={stripe[1]} />
    <rect y="10.67" width="24" height="5.33" fill={stripe[2]} />
    {code === 'ca' && <path d="M12 2.2 13.2 5h2l-1.6 1.5.7 2.2L12 7.4 9.7 8.7l.7-2.2L8.8 5h2z" fill="#d52b1e" />}
    {code === 'ch' && <path d="M10 3h4v3h3v4h-3v3h-4v-3H7V6h3z" fill="#fff" />}
    {code === 'se' && <path d="M7 0h2v16H7zM0 7h24v2H0z" fill="#fecc00" />}
    {code === 'fi' && <path d="M7 0h3v16H7zM0 6.5h24v3H0z" fill="#003580" />}
    {code === 'us' && <path d="M0 1h24v1H0zm0 3h24v1H0zm0 3h24v1H0zm0 3h24v1H0zm0 3h24v1H0z" fill="#fff" />}
    <rect x=".3" y=".3" width="23.4" height="15.4" fill="none" stroke="#ffffff55" strokeWidth=".6" />
  </svg>
}
