# 14 Engine Foundations

## Repo layout (monorepo)
```
hockey-sim/
  engine/        Gradle multi-module build (Java 21+)
    core/        all sim logic, one module with packages
      src/main/java/.../
        model/       entities from doc 00 (records where immutable)
        calendar/    dates, weekdays, start time slots
        rng/         seeded streams
        sim/         game sim
        lifecycle/   development, aging, injuries, morale, retirement
        draft/       classes, lottery, pool, WJC
        contracts/   cap, contracts, FA
        ops/         schedule, standings, playoffs, Olympics, flavour
        staff/       coaches, GMs, front office AI
        history/     awards, HoF, records, storylines
        storage/     SQLite schema + checkpoint writer (JDBC)
        League.java  state machine (orchestrator)
    cli/         thin entry point: create, sim, export, calibration batch runs
  api/           Spring Boot (depends on engine/core)
  params/        JSON/TOML, versioned
  tooling/       Python: scrape, reality, fits, calibration
  web/           Vite React
  docs/
```
One core module with packages to start. Split into more Gradle modules later only if it helps.

## Extension seams
Cheap interfaces built from the start so future features (PvP, user GM, hosting) plug in without rewrites. Only these; no speculative frameworks.

| Seam | Interface | Enables later |
|---|---|---|
| Team decisions | `TeamController` (lines, callups, trades, signings, draft picks). Default implementation: AI front office (09) | Human GM, PvP (two humans each control a team), LLM GMs from GM Trade Wars |
| Trade proposals | Trades go through a proposal/accept/reject flow, not direct mutation | Human-to-human trade negotiation |
| Persistence | Repository interfaces over storage. Default: SQLite via JDBC | A server database (Postgres) for hosted multiplayer |
| Sim control | `league.advance(until)` as the only way time moves; events emitted per day | Turn-based PvP pacing, live UI updates, notifications |
| Events | Engine emits domain events (game final, trade, injury, signing) | News feed, recaps, websocket updates for a multiplayer UI |
| Determinism | Seeded RNG streams (below) | Replays and fair PvP (same seed, same outcomes) |

## Calendar model
The league runs on a real calendar, not abstract "rounds".
- Every game has a **date (with weekday) and a start time slot** (afternoon or evening). No time zones.
- Regular season spans about 26 weeks, early October to mid April.
- Teams do not play every day. Game density varies by weekday like the real NHL: heavy Tuesday, Thursday and Saturday, light Monday and Wednesday, some Sunday matinees.
- Fixed breaks: holiday break (Dec 24 to 26), Olympic break in February in Olympic years.
- Start slots are display and ordering only. Games on the same day involve different teams, so they sim independently in one batch.

## Season state machine
```
Preseason
  schedule, prospect callups, captains, lines, projections
RegularSeason (day by day on the calendar)
  WJC (late Dec to early Jan)
  January: mid-season rating tick, THEN second prospect callup window
  Olympic break (Feb, Olympic years) | trade deadline
  Emergency FA signings and IR moves any day
Playoffs (4 rounds, every-other-day style series scheduling)
StaffChanges        coach and GM firings and hirings
Awards
Retirements         + HoF, retired numbers, player-to-coach pipeline
DraftLottery
Draft (late June)
ReSigning + Buyouts
FreeAgency (July 1, waves by day, asks decay)
Development         aging, development, rating history snapshot
Rollover            cap update, contract years tick, new season
-> Preseason
```
- Retirements happen before FA so retirees never enter the market.
- Development runs at the end of summer so new ratings appear at preseason.

## Daily loop (regular season and playoffs)
1. Batch-sim all games on today's date.
2. Post-game: injuries, chemistry, stats.
3. Daily events: injury recovery, trades (if the window is open), leftover FA signings.
4. Periodic events: morale (weekly), line re-sort (about every 10 games per team), date-based events (WJC, Olympics, deadline).
5. Checkpoint to SQLite.

## Engine API
- `League.create(config, params, seed)`
- `league.advance(until)` where `until` is: N days, a date, a phase, an event (deadline), or N seasons. Every UI sim button maps to one of these.
- Reads go straight to SQLite, not through the engine.

## RNG
- Master seed derives one independent RNG stream per (subsystem, season), using
  Java's splittable/seedable generators (java.util.random).
- Changing one system's code does not reshuffle another's results. Every season is reproducible on its own.
- Determinism test: same seed + same params = identical league DB.

## Params files
| Folder | Written by | Format | Examples |
|---|---|---|---|
| authored/ | By hand | TOML (comments allowed) | Archetype shapes, coach style fits, chemistry matrices, award voter biases, league rules (cap, roster and pool limits) |
| fitted/ | Python enabler scripts from the Reality DB | JSON | Base rates, aging curves, NHLe, draft value curve, contract model, demographics, voter weights |
| tuned/ | Optuna calibration runs | TOML | Sim effect sizes |

- **League config** is separate from params: per-league choices (seed, start year, team names, toggles such as the 50-contract limit test).
- **Versioning**: the params folder has a version and hash, stored in each league save. Everything in git.
- **Validation at load**: every value type- and range-checked; the engine refuses to start on bad params.

## Testing
| Test | Catches |
|---|---|
| Unit tests | Formula bugs (probabilities sum to 1, no negative rates, cap math) |
| Determinism | Same seed + params = identical league DB (hash compare) |
| Invariants (every sim day) | Roster limits, 2+ goalies, cap compliance, pool <= 30, no player on two teams, no retired or dead player dressing, player goals = team goals |
| Calibration regression | 20+ simmed seasons within tolerance of real NHL targets after every engine change |
| Golden league | Fixed seed with recorded summary stats; flags unexpected changes |
| Long-run drift | 100-season runs checking wide guardrails (OVR inflation, runaway scoring, cap breakage, never-ending dynasties); eras within the guardrails are allowed (see 11) |
| Performance benchmark | Seconds per season |

## Debug tools
CLI first; a hidden dev tab in the app later for the game, player and trade inspectors.

| Tool | Shows |
|---|---|
| Game inspector | Replays a game from its seed with the full segment log (on-ice units, rates, rolls) |
| Player inspector | Development broken down by term each offseason, rating history, morale reasons, chemistry pairs |
| Trade inspector | Both sides' valuations, fit modifiers and needs for a trade; log of near-miss trades |
| Calibration report | Sim vs real distribution charts after each calibration run |
| Season health report | Anomalies: teams over cap, scoring outliers, rating drift, empty FA pool |
