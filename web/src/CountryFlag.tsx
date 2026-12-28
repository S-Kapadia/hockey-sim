import { countryFlagCode } from './flags'
import 'flag-icons/css/flag-icons.min.css'

export function CountryFlag({ nationality }: { nationality?: string | null }) {
  const code = countryFlagCode(nationality)
  if (!code) return <span className="country-flag country-flag-unknown" aria-hidden="true">?</span>
  return <span className={`country-flag fi fi-${code}`} aria-hidden="true" />
}
