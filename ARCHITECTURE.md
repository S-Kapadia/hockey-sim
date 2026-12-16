# Architecture

Status snapshot. Design intent lives in `docs/` (doc 14 is the detailed engine spec,
doc 16 is the working agreement); this file tracks what actually exists.

## What exists today

### `tooling/scrape/` — the data scraper (done, D1)
Python package. Pulls NHL web/stats API, MoneyPuck CSVs, and Hockey-Reference award
voting into `data/raw/` (gitignored), with a CSV manifest, per-source rate limiting,
retry/backoff, and file logging. CLI (`typer`) exposes per-source commands plus
`scrape all` / `coverage` / `retry-failed`. Tests run against fixtures in
`tooling/scrape/samples/`, never the network.

### `tooling/reality/` — the Reality DB (done, D2a/D2b)
Python package, same layout as `scrape`. Reads `data/raw/`, writes clean
season-partitioned Parquet tables to `data/clean/` (games, events, shifts,
player/goalie game stats, players, rosters, draft_picks, award_votes, and the four
MoneyPuck tables), plus DuckDB views over them in `data/reality.duckdb`. Includes a
validation report (game counts, box score vs. play-by-play cross-checks, orphan ID
checks, duplicate detection). Tests use synthetic fixtures, no network.

### `tooling/fits/` — parameter fitting (in progress, D2c)
Python package. Reads the Reality DB, fits engine parameters and writes them to
`params/fitted/` as versioned JSON. First output: `params/fitted/base_rates.json`
(danger-tier goal rates, TOI by line/pair/PP/PK), documented in
`docs/reports/d2c-base-rates.md`.

### `tooling/calibration/` — calibration harness (not started)
Placeholder only (`tooling/calibration/.gitkeep`). Will run simmed seasons against
Reality DB targets and feed Optuna-tuned parameters into `params/tuned/`, per doc 15
phase D3.

## Planned modules

| Module | Stack | Status | Notes |
|---|---|---|---|
| `engine/core` | Java 21, Gradle | Not started | Sim logic in packages: model, calendar, rng, sim, lifecycle, draft, contracts, ops, staff, history, storage (SQLite via JDBC), `League.java` orchestrator. See doc 14 |
| `engine/cli` | Java 21 | Not started | Thin entry point: create/sim/export/calibration batch runs |
| `api/` | Spring Boot | Not started | Depends on `engine/core`; single JVM process also serves the built frontend |
| `web/` | Vite + React + TypeScript | Not started | Frontend |
| `params/` | JSON/TOML | Partial | `authored/` (hand-written, not started), `fitted/` (from `tooling/fits/`, base rates landed), `tuned/` (from `tooling/calibration/`, not started) |

## Build ownership and extension seams

All of the above is built modularly, phase by phase, with each phase self-contained and tested before the next begins. Future features (for example a PvP mode) plug into the extension seams described in docs/14.
(doc 15), with a review checkpoint after each phase. Module boundaries follow the
engine package layout above; cross-module access goes through small interfaces —
notably the extension seams defined in doc 14 (`TeamController`, a trade
proposal/accept/reject flow, repository interfaces over storage, `league.advance`
as the only time-advance entry point, and domain events) — so that Samay's future
features (e.g. a PvP mode) plug in without rewrites. Full detail in doc 16.
