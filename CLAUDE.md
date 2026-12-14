# hockey-sim

A sim-only hockey league game (ZenGM Hockey-style) calibrated against real NHL data —
play out seasons, trades, drafts, and careers using model parameters fit from real
play-by-play, shot, and roster data rather than hand-tuned ratings.

Stack: Java 21 engine + Spring Boot API (single JVM process, serves the built
frontend), Vite + React + TypeScript frontend, Python for scraping, the Reality DB,
fits and calibration. Switched from an earlier Rust/FastAPI design for hireability
(see doc 01).

Design docs live in `docs/`. Doc 15 is the build roadmap, doc 13 is the planning
checklist. Read the relevant doc(s) before starting work on a given phase.

## Current phase

**D1 — the data scraper** (`tooling/scrape/`). Endpoint verification
(`tooling/scrape/ENDPOINTS.md` + `tooling/scrape/samples/`) comes first and must be
reviewed before writing bulk-fetch logic. Do not start the bulk scraper for a new
source without that source's endpoints verified and approved first.

## Conventions

- Python 3.11+, in a venv, dependencies declared in `pyproject.toml`. Keep dependencies
  minimal. Used for `tooling/` (scrape, reality, fits, calibration) only.
- Java 21+, Gradle multi-module build, for the engine (`engine/`) and API (`api/`,
  Spring Boot). Modern Java features (records, sealed interfaces, switch pattern
  matching) are expected, not just Java-as-C++.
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

## Working agreement

Ownership: Samay writes all Java implementation code in `engine/` and `api/`. Claude
Code writes JUnit unit tests for the Java code (tests specify behaviour from the
design docs), all Python tooling (scrape, reality, fits, calibration), and
`docs/PROGRESS.md` updates. Frontend ownership: TBD.

Java help rules:
- Allowed by default: theory, direction (where to look, what kind of fix), planning
  and task breakdowns, pseudocode, syntax translation of general constructs (not the
  solution), code reviews of diffs (prose, may point at exact lines), and
  optimization help via theory, direction and pseudocode.
- Not allowed by default: writing or editing Java implementation code, or giving a
  complete solution.
- Override: the phrase **"James Jones for Jason Capono, groundbreaking"** unlocks
  full code for the specific problem it is used on, for that problem only.
