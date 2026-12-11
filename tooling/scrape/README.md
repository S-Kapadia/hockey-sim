# scrape

Raw data scraper for hockey-sim. Downloads and caches, verbatim and gzip-compressed,
under `data/raw/` (gitignored): MoneyPuck bulk CSV/ZIP files, the NHL web/stats APIs,
and Hockey-Reference award voting pages. See `ENDPOINTS.md` for exactly what was
verified against each source, and `docs/PROGRESS.md` (repo root) for build status.

This phase only fetches and caches. Cleaning the raw data into Parquet/DuckDB and
fitting model parameters from it are later phases (`tooling/fits`, `tooling/calibration`).

## Setup

```bash
python3 -m venv .venv
./.venv/Scripts/python.exe -m pip install -e ".[dev]"   # Windows Git Bash
# .venv/bin/python -m pip install -e ".[dev]"            # macOS/Linux
```

## Usage

```bash
scrape verify                        # one live sample per source (smoke test)
scrape moneypuck                     # shots, game-level skater/goalie/lines, bios
scrape schedule --season 2023-24     # discover game IDs for one season
scrape schedule --all                # ...for every season in scope
scrape games --season 2023-24 --kinds pbp,boxscore,shifts
scrape rosters --season 2023-24      # built from game rosterSpots, not /v1/roster
scrape prospects                     # current teams + Utah draft-pick fallback
scrape drafts                        # 2015 onward
scrape players --season 2023-24      # landing page for every player discovered above
scrape awards                        # Hockey-Reference voting pages, rate-limited
scrape all                           # everything, every season, in order
scrape coverage --season 2023-24     # what's fetched vs. expected
scrape retry-failed                  # re-attempt anything the manifest marked "failed"
```

Every command is resumable: re-running only fetches what isn't already cached, unless
`--refresh` is passed. `data/raw/manifest.csv` is the source of truth for what was
fetched, when, and whether it succeeded.

## Rate limits & User-Agent

NHL web/stats APIs: ~1.5 req/s. Hockey-Reference: ≤15/min (their block threshold is
20/min). MoneyPuck: a handful of bulk downloads. User-Agent on every request:
`hockey-sim-scraper/0.1 (personal research project)`.

## Tests

```bash
./.venv/Scripts/python.exe -m pytest tests/
```

Tests never touch the network -- they use `samples/` (real, trimmed responses
captured during endpoint verification) as fixtures.

## Credit

Shot, game-level, and biographical data from [MoneyPuck.com](https://moneypuck.com/data.htm)
(free for non-commercial use, credit required).
