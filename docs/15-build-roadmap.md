# 15 Build Roadmap

Principles:
- **Data first**: the scraping track is independent of the engine, so it is built before the engine project starts. Real base rates and real rosters are then available from day one, and the engine never runs on placeholder numbers for long.
- **Real rosters early**: the league is built from slot-matched real 2026-27 rosters as soon as the player generator exists.
- Every phase ends with something you can run and look at.

## Order
1. Data track D1 and D2 (Python, standalone).
2. Engine track E0 onward, using the Reality DB outputs.
3. D3 calibration starts once a season can sim, and re-runs after every later phase.
4. App track A1 after E3.

## Data track (first)
| Phase | Build | Output |
|---|---|---|
| D1 Scrape | MoneyPuck bulk, NHL API per-game pull (2019-20 onward), player pages, real 2026-27 rosters and prospect pools, Hockey-Reference awards; raw cache | Raw data on disk |
| D2 Reality DB and fits | Clean tables, base rates, demographics, aging curves, NHLe, draft value curve, award voter weights, archetype clustering, roster templates | fitted/ params files |
| D3 Calibration | Optuna harness calling the engine, calibration report, regression thresholds | tuned/ params files (after E3) |

## Engine track
| Phase | Build | Milestone |
|---|---|---|
| E0 Skeleton | Gradle multi-module Java project, params loader and validation, RNG streams, calendar, SQLite storage (JDBC), CLI stub, determinism test, CI (GitHub Actions running tests) | `create league` writes an empty valid save |
| E1 Players and real rosters | Player model, archetype shapes, composites, OVR, generator with real demographics; slot-matching from real 2026-27 rosters and prospect pools, parody names, real alignment, seeded rivalries | The real-template league, inspectable |
| E2 Game sim | Shift-segment sim, lines builder, goalies, all per-game stats, three stars, in-game injuries, real base rates | Sim one game; game inspector shows the segment log |
| E3 Season | Schedule generator, standings (L10), playoffs, daily loop, IR and emergency signings, season stats | Full season in under a second; season health report; first calibration (D3) |
| E4 Lifecycle | Development (level fit, mid-season tick), aging, morale, chemistry, injuries, retirement, deaths | Multi-season runs without rating drift |
| E5 Pipeline and money | Draft, lottery, prospect pool (windows, limits), WJC, contracts, cap, FA (decay, emergency), year 1 backdated contracts | Rookies arrive, teams stay cap compliant over many seasons |
| E6 Front office | Coaches (styles, development, carousel), GMs, team state, trades (valuation, search, pick protection) | Realistic transaction volume over many seasons |
| E7 History | Awards and voting, honours, HoF (legacy points), records, league and team history, team HoF, news feed, notable performances, power rankings, Olympics, template recaps | A long-running league with a readable history |

## Long-run test horizon
Multi-season milestones use long runs (20, 50, 100 seasons) as **stability tests**, not gameplay requirements. Slow problems only show over decades: rating inflation, scoring creep, cap breakage, endless dynasties, HoF and records filling up too fast or too slow. A long run takes seconds to minutes, so it is a cheap check.

## App track
| Phase | Build | When |
|---|---|---|
| A1 Thin viewer | Spring Boot API + minimal pages: standings, game summary, player page | After E3 |
| A2 Full app | All pages, sim controls, Hockey GM style, dark mode | Alongside E4 to E7 |
| A3 Extras | LLM recaps, dev tab inspectors, quality of competition, performance polish | After E7 |

## Open at build time
Contracts data source, exact SQL and indexes, all [P] and [F] items in 13.
