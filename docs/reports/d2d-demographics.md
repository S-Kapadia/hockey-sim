# D2d demographics report

Generated 2026-12-21T04:25:45.440565+00:00. Seasons: 2019-20, 2020-21, 2021-22, 2022-23, 2023-24, 2024-25, 2025-26.
Population: 1926 distinct players rostered in a completed season.
Every value is **central (pooled)** with a **range** = min-max of the per-season value, same
convention as D2c. `n/a` means too little data to trust (see min-sample thresholds in `demographics.py`).

## Nationality share (top 15 by pooled n, of rostered skaters+goalies)

| Country | Share | NHL reference |
|---|---|---|
| LVA | 0.00526 (range 0.00463-0.00659) | - |
| CHE | 0.01174 (range 0.0105-0.0141) | - |
| USA | 0.2905 (range 0.27-0.306) | modern NHL ~28-29% American |
| RUS | 0.05601 (range 0.0492-0.0668) | modern NHL ~5-6% Russian |
| FIN | 0.05115 (range 0.0469-0.0559) | modern NHL ~4-5% Finnish |
| DEU | 0.00837 (range 0.00765-0.00927) | - |
| NOR | 0.00162 (range 0.00087-0.00376) | - |
| SWE | 0.09811 (range 0.0926-0.109) | modern NHL ~8-9% Swedish |
| FRA | 0.00283 (range 0.00096-0.00404) | - |
| CZE | 0.0332 (range 0.0282-0.038) | modern NHL ~2-3% Czech |
| SVK | 0.00945 (range 0.00765-0.0111) | - |
| DNK | 0.00661 (range 0.00556-0.00908) | - |
| GBR | 0.00148 (range 0.00094-0.00261) | - |
| AUT | 0.00283 (range 0.00192-0.00404) | - |
| CAN | 0.4107 (range 0.4-0.42) | modern NHL ~43-44% Canadian |

## Height / weight by position

| Position | Height (cm) | Weight (kg) |
|---|---|---|
| C | 185.2 (range 185-185) | 89.57 (range 89.3-89.7) |
| L | 185.3 (range 185-186) | 90.99 (range 90.5-91.3) |
| R | 185.1 (range 185-185) | 90.63 (range 90.3-91) |
| D | 187.6 (range 187-188) | 92.58 (range 92-93) |
| G | 189.7 (range 189-190) | 91.5 (range 91-92.6) |

_Reference: modern NHL skaters average roughly 185-186cm / 90-92kg; goalies run a little taller._

## Birth month distribution (relative age effect cross-check)

| Month | Share |
|---|---|
| Jan | 0.1038 (range 0.0878-0.117) |
| Feb | 0.102 (range 0.0964-0.108) |
| Mar | 0.1026 (range 0.0945-0.107) |
| Apr | 0.08475 (range 0.0755-0.0918) |
| May | 0.1047 (range 0.101-0.113) |
| Jun | 0.07895 (range 0.0736-0.0861) |
| Jul | 0.09393 (range 0.0856-0.102) |
| Aug | 0.06559 (range 0.0612-0.0704) |
| Sep | 0.06491 (range 0.0588-0.0707) |
| Oct | 0.07422 (range 0.0688-0.0791) |
| Nov | 0.06248 (range 0.0565-0.068) |
| Dec | 0.06208 (range 0.0583-0.0646) |

_Reference: minor hockey's Jan 1 age-class cutoff produces a well-documented relative age effect -- players born Jan-Mar are historically over-represented versus Oct-Dec._

## Handedness by position

| Position | Shoots left (share) |
|---|---|
| C | 0.6435 (range 0.631-0.666) |
| L | 0.8988 (range 0.886-0.917) |
| R | 0.3307 (range 0.29-0.364) |
| D | 0.5858 (range 0.568-0.599) |

Goalies catching right (the rare hand per 02): 0.06082 (range 0.041-0.0756)

## Handedness by nationality (skaters, pooled across all seasons, shoots-left share)

Countries with fewer than 30 distinct players in the window are omitted (too noisy).

| Country | Shoots left | n |
|---|---|---|
| CAN | 0.597 | 682 |
| USA | 0.512 | 469 |
| SWE | 0.712 | 170 |
| RUS | 0.798 | 104 |
| FIN | 0.756 | 82 |
| CZE | 0.654 | 55 |

## Names and birthplaces

Per-country male first-name and surname pools (Faker locale, transliterated to Latin script; targets 800 first names and 2500 surnames) and birthplace tables (top 100) are in the JSON only (`names_and_birthplaces_by_country`) -- too large for a report table. Intended for 02's generation pipeline to sample fictional players' names and birthplaces by nationality.

Countries covered: 28.

## Limitations

- Population is *rostered* players only (appeared on an NHL roster in a completed season) -- this
  is the right population for 02/05's fictional-player generation, but it means draft picks who
  never made the NHL contribute nothing here (they're covered separately by 05's draft/prospect fits).
- `birth_country` and `shoots_catches` come straight from each player's NHL landing page; no
  independent cross-check source exists for either, unlike base rates' MoneyPuck-vs-pbp checks.
