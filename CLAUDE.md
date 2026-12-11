# hockey-sim

A sim-only hockey league game (ZenGM Hockey-style) calibrated against real NHL data —
play out seasons, trades, drafts, and careers using model parameters fit from real
play-by-play, shot, and roster data rather than hand-tuned ratings.

Design docs live in `docs/`. Doc 15 is the build roadmap, doc 13 is the planning
checklist. Read the relevant doc(s) before starting work on a given phase.

## Current phase

**D1 — the data scraper** (`tooling/scrape/`). Endpoint verification
(`tooling/scrape/ENDPOINTS.md` + `tooling/scrape/samples/`) comes first and must be
reviewed before writing bulk-fetch logic. Do not start the bulk scraper for a new
source without that source's endpoints verified and approved first.

## Conventions

- Python 3.11+, in a venv, dependencies declared in `pyproject.toml`. Keep dependencies
  minimal.
- Tests never hit the network — use the fixtures in `tooling/scrape/samples/`.
- `data/` is gitignored and must never be committed. It's the scraper's cache/output,
  not source.
- User-Agent for all scraping: `hockey-sim-scraper/0.1 (personal research project)`.
- Rate limits: NHL web/stats APIs ~1-2 req/s. Hockey-Reference **≤15 req/min** (their
  block threshold is 20/min; violators can be blocked up to a day) — small, targeted
  pulls only.

## Working rules

- Stop at phase checkpoints (e.g. endpoint verification, a completed source) for review
  before continuing.
- Ask before changing scope — new sources, new seasons, different libraries, etc.
- Commit in small steps with clear, specific messages as work progresses.
- At the end of each work session, update `docs/PROGRESS.md` (status, current focus,
  decisions, issues).
