# 12 App Architecture and UI

## Architecture
```
Frontend: Vite + React + TypeScript (static build, served by FastAPI)
        |  HTTP (localhost)
FastAPI  -- recaps (LangChain), future GM Trade Wars hook
        |  in-process call (PyO3, no network)
Rust engine crate  -- all sim systems, deterministic RNG
        |
League DB: SQLite (one file per league)

Python tooling (same bindings):
  Reality DB (DuckDB) scraping, enabler fits, calibration harness (Optuna)
        |
  params/ (versioned JSON/TOML loaded by the engine)
```

- **Engine (Rust)**: modules for generator, sim, lifecycle, draft, contracts, ops, coaches, frontoffice, history. Owns the phase state machine. Crates: rand + rand_chacha, rand_distr, serde, rusqlite, rayon.
- **Bindings**: PyO3 + maturin. The engine releases the GIL during long sims.
- **API**: FastAPI, the only service. Also serves the built frontend, so the app is one local process.
- **Frontend**: Vite + React + TypeScript. Suggested libraries: TanStack Table (sortable stat tables), TanStack Query (API data), a chart library (Recharts or visx), Tailwind.
- **Python tooling**: scraping (httpx, BeautifulSoup), Reality DB (DuckDB, pandas/polars), fits (scikit-learn, statsmodels, scipy), calibration (Optuna, rayon-parallel seasons), recaps (LangChain, LangSmith).
- **CLI**: create league, sim N days/seasons, run calibration.

## Visual design
Hockey GM style: dense sortable tables, team colour accents, dark mode. Function over flash.

## Deployment
Local only. If hosting ever happens, it needs a server with a persistent disk (VPS or Fly.io style), not serverless (Vercel can't run the engine or keep SQLite files).

## Engine principles
- World state lives in memory (Rust structs) while simming. SQLite is persistence and the query layer for the UI.
- Checkpoint writes at end of day or phase, as bulk inserts in one transaction.
- Formulas are data-driven: weights and curves live in params files so tuning needs no recompile.
- One seeded ChaCha RNG stream per subsystem. Same seed = same league.

## Databases
| DB | Tech | Role |
|---|---|---|
| League DB | SQLite, one file per league | Save file: current state + all history. Read by FastAPI, written by the engine |
| Reality DB | DuckDB + Parquet | Dev-time only. Real NHL data for fitting and calibration targets. Never shipped with a league |
| Params | Files (JSON/TOML), versioned in git | Fitted and tuned values the engine loads |

League DB details:
- WAL mode so the API can read while the engine writes.
- Game log retention: full detail for the current and previous season, minimal result rows after that, with exceptions for Cup Finals, notable playoff games and international medal games (00).

## Sim controls
Sim day, week, to the trade deadline, to the end of the regular season, to the end of the playoffs, full season, N seasons.

## Pages
**League**: standings (with L10), stat leaders, schedule, playoff bracket, transactions log, news feed, power rankings, on this day.

**Game**: final score, scoring summary (period, time, scorer, assists, strength), Three Stars.

**Team**: roster, lines, cap sheet, prospect pool, coach, captains, franchise history (season by season), franchise leaders (basic and advanced), records, retired numbers, team Hall of Fame (players and coaches), rivalries.

**Player**:
- Bio (nationality, birthplace, height, weight, shoots, archetype mix, traits, morale, number)
- Stats: basic, advanced, season and career highs
- Ratings history by season
- Every stats and ratings row shows team and league (NHL, JR, NCAA, EUR, AHL, WJC, OLY)
- Contract, career earnings, injuries, transactions, awards, honours, notable performances
- Career timeline

**Coach**: record, teams, Cups, development track record.

**History**: league history (season-by-season summary), awards with voting results, All-NHL teams, draft history with re-grades, records, HoF, international tournaments, season recaps, notable games archive, notable performances.

**People**: birth year; death year and age at death once deceased.

## Performance targets
- Full season in well under a second in the Rust engine.
- 50 seasons in seconds to a minute (template recaps).
- Calibration: many seasons in parallel across cores.
