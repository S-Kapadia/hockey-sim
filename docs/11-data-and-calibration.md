# 11 Data and Calibration

Fully fictional league, but every distribution comes from real data. Writes: Reality DB, fitted model parameters. Read by: 02 to 10.

## Sources
| Source | Use | Notes |
|---|---|---|
| NHL API (api-web.nhle.com) | Bios, nationality, height, weight, birth dates, game and season stats | Unofficial but open JSON |
| Hockey-Reference | Historical stats, award voting tables, draft history | No API. Scrape slowly (about 20 requests/min limit), cache everything |
| MoneyPuck | Shot-level data, xG | Bulk CSV downloads |
| PuckPedia / CapWages | Contracts | For the contract value model |
| EliteProspects | Junior and European leagues | Paid API; NHL API player pages likely cover enough for NHLe instead |

## Data window
- **2019-20 onward** (through the latest completed season, plus the current season once complete).
- All base rates are per 60 or per game, so shortened COVID seasons still count.
- Exceptions:
  - **Home ice**: exclude 2020-21 (no fans) and the 2020 bubble playoffs.
  - **Season-total targets** (how many 50-goal scorers, 100-point players): normalize to a full season pace (per 84 games) so short seasons don't skew counts.
  - **Schedule shape**: use only full-length seasons.
- Optional: weight recent seasons slightly more, since scoring has trended up.

### D2c fit scope and E2 calibration targets

All D2c base-rate and calibration-target fits use completed regular-season games
only (`games.game_type = 2`) from 2019-20 through 2025-26. Playoffs and the
in-progress 2026-27 season are excluded. The fit materializes one shared regular-
season game key and applies it to events, skater/goalie game stats, shifts,
penalties, production, and targets; shift rows are deduplicated by player, game,
period, and start/end time.

The fitted target values are in `params/fitted/base_rates.json` and are used by
the E2 season report and D3 calibration:

| Target | D2c central value / range | Notes |
|---|---:|---|
| PP conversion | 21.276%; 19.829–22.194% | Seven completed regular seasons |
| Team-game shots spread | Mean 30.069; SD 6.877; p05 19; p95 42 | One team's shots on goal |
| Team-game goals spread | Mean 3.052; SD 1.738; p05 0; p95 6 | Regulation plus OT, shootout winner excluded |
| Team-game PP-opportunity spread | Mean 2.778; SD 1.367; p05 1; p95 5 | Per team-game |
| OT / shootout rate | 22.374% / 7.356% | Regulation games reaching OT / shootout |
| 84-game point ranks | 1st 142.14; 10th 103.32; 25th 88.33; 50th 76.43 | Per-season points/game scaled to 84 games; minimum GP scaled from 40/82 |
| Players with 100+ points | 12.29 | Mean per full-season pace |
| Top-one / top-five mean P/60 | 4.757 / 4.309 | All situations; at least 800 regular-season minutes |
| Top defenseman points | 91.83 | Mean across six completed seasons; 2020-21 excluded due to shortened schedule |

These include the E2 additions for PP conversion, team-game spreads, OT and
shootout, production concentration, P/60 with its 800-minute eligibility floor,
and top-D points. They are target values, not runtime guarantees; current
misses are listed for D3 in `docs/PROGRESS.md` and `docs/03b-sim-math.md`.

## Scraping plan

### Sources and what each provides
| Source | Access | Provides | Notes |
|---|---|---|---|
| MoneyPuck | Bulk CSV downloads | Shot data (xG, rush and rebound flags), game-level skater, goalie and line data, player bios | Free for non-commercial use, credit MoneyPuck. Shot files exclude blocked shots |
| NHL Web API (api-web.nhle.com) | Undocumented JSON, no key | Schedules, play-by-play, box scores, rosters, player pages (career season totals incl. junior, AHL and European leagues), draft | Poll politely |
| NHL Stats API (api.nhle.com/stats/rest) | Undocumented JSON | Shift charts, stat tables | Shift charts give shift starts and ends |
| Hockey-Reference | Web pages only | Award voting tables, historical summaries | Max 20 requests per minute or blocked for up to a day; small targeted pull only |
| Contracts | To decide | AAV, term, signing age and stats | PuckPedia and CapWages have their own terms; check before scraping, or build a smaller dataset another way |

### Phases
1. **Bulk downloads** (minutes): MoneyPuck shots, game-level data and bios for 2019-20 onward.
2. **Per-game NHL API pull** (one-time, a few hours at a polite rate): play-by-play, box score and shift chart for every regular season and playoff game since 2019-20. About 10k games x 3 endpoints.
3. **Player pages**: every player in the window. Career season totals by league feed NHLe, aging curves, demographics and draft outcomes.
4. **Hockey-Reference**: award voting tables for the window (a few dozen pages, well under the rate limit).
5. **Contracts**: source to be decided.

### Caching and pipeline
- Every raw response saved to disk (compressed JSON or CSV) keyed by URL. Never re-fetched. Resumable after interruption.
- Raw files -> normalized staging tables (Parquet) -> Reality DB (DuckDB) -> derived target tables (base rates, spreads) -> versioned params files.
- Each stage is a re-runnable script, so changing a derivation never requires re-scraping.

### Known gaps (authored or tuned instead of measured)
- **Shot placement on the net** (glove high, five hole): not in public data. Zone tendencies are authored, then tuned.
- **One-timers**: not a tracked shot type. Inferred from pass-then-shot sequences or authored.
- **Injuries**: no clean public injury dataset. Estimated from games missed, or authored.
- **Hits, giveaways, takeaways**: arena scorer bias; use league averages only.
- **Blocked shots**: not in MoneyPuck shot files; taken from NHL API play-by-play.

## Reality DB
DuckDB or Parquet. Raw tables plus derived target tables.

## Enabler projects
Each is standalone and outputs parameters the engine loads.

| Project | Output | Used by |
|---|---|---|
| Archetype discovery | GMM over per-60 profiles: archetype means, covariances, frequencies | 02 |
| Demographics | Nationality, height, weight, birth month, name and birthplace tables | 02, 05 |
| Aging curves | Delta method by position and archetype | 04 |
| Injury distributions | Types, durations, hazard by age and position | 04 |
| NHLe | League translation factors | 05 |
| Draft value curve | P(regular), P(star), expected games by pick | 05, 09 |
| Contract value model | AAV and term from production, age, position | 06 |
| Award voter model | Feature weights per award, fitted to real voting | 10 |

## Calibration philosophy: loose, so eras can form
- **Tight at the start**: a league starting from modern-NHL conditions (talent
  pool, rules, roster templates) reproduces modern-NHL outcomes in its opening
  seasons.
- **Loose over time**: the league is then free to drift into its own eras,
  driven by its talent pool, coaching trends (08) and roster building — not
  pinned to modern-NHL numbers forever.
- **Targets are ranges, not exact values**, with wide guardrails that only catch
  genuinely broken behavior (e.g. goals per team per game roughly 2.5 to 3.8),
  not nudge the sim toward a single "correct" number every season.
- **The long-run pull back toward modern NHL is gentle** — enough that the
  league can't run away into absurdity, loose enough that multi-season eras can
  actually form and resolve.
- Eras are produced by talent cohorts, coaching trends (08), and roster
  building choices, not by the calibration harness itself.

## Calibration harness
1. Optuna (Python) proposes parameters, writes a params JSON, and calls the Java
   engine CLI, which sims N seasons in memory (in parallel) and returns metrics JSON.
2. Compare against Reality DB targets.
3. Auto-tune parameters (Optuna).
4. Run as a regression test after engine changes, so no change pushes stats away from the NHL.

### Metrics
- Goals, shots, sh%, sv% per game and spreads
- PP %, PP goal share, EN goals, OT and SO rates
- Points by position and archetype, scoring leader distribution
- Goalie sv% spread, season-to-season goalie correlation
- Aging and development patterns
- Draft outcome rates by pick
- Contract AAV distribution and cap usage
- Injury games lost per team
- Trade volume per season
- Retirement age distribution

### E5 calibration targets
- Across a 20-season sim, skater Elite/Star/Top-line counts and goalie Star+
  counts should remain within ±15% of Year 1. If counts drift down, raise
  round-one and goalie ceilings first; do not compensate by raising late-round
  ceilings.
- Rounds 3–7 should produce roughly one star per draft class.
- Against the D2 draft value curve, about 90% of picks 1–5 should reach 200
  games played, about 60% of first-round picks, and about 10% of round 5+
  picks. These are calibration targets, not hard guarantees.
