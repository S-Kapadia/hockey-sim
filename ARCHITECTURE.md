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

### `tooling/fits/` — parameter fitting (D2c/D2d fits landed)
Python package. Reads the Reality DB, fits engine parameters and writes them to
`params/fitted/` as versioned JSON. First output: `params/fitted/base_rates.json`
(danger-tier goal rates, TOI by line/pair/PP/PK), documented in
`docs/reports/d2c-base-rates.md`.

### `tooling/calibration/` — calibration harness (not started)
Placeholder only (`tooling/calibration/.gitkeep`). Will run simmed seasons against
Reality DB targets and feed Optuna-tuned parameters into `params/tuned/`, per doc 15
phase D3.

### `engine/core` + `engine/cli` — engine, roster generation, and game sim (E0–E2)
Gradle multi-module Java 21 project (root + `core` + `cli`, Kotlin DSL, a version
catalog). Compiles via `tasks.withType<JavaCompile> { options.release.set(21) }`
rather than a Gradle Java toolchain — only JDK 24 is installed locally, and a
toolchain request for 21 would need an actual JDK 21 (or network access to
auto-provision one via the foojay resolver, which wasn't used). 269 JUnit tests
across core and CLI, all passing; CI (`.github/workflows/ci.yml`) runs them
alongside the existing Python tooling pytest matrix (scrape/reality/fits).

`engine/core`'s `com.hockeysim.engine` packages:
- `model` — `LeagueConfig` (per-league creation config: name, seed, start season,
  start date).
- `calendar` — `Phase` (a 12-phase state machine with fixed day-counts, except
  `ROLLOVER`), `AdvanceTarget` (sealed: `Days`/`UntilDate`/`UntilPhase`/`Seasons`/
  `UntilEvent`), `LeagueCalendar` (`start`/`resume` factories).
- `rng` — `Subsystem` (enum) + `RngStreams`, one deterministic stream per
  `(subsystem, season)`, derived from the master seed via a SplitMix64-style pure
  function (`java.util.SplittableRandom`).
- `storage` — `Database` (JDBC open), `Migration`/`Migrations`/`MigrationRunner`
  (versioned, transactional, idempotent), `LeagueRepository`/
  `SqliteLeagueRepository`, `CalendarStateRepository`/
  `SqliteCalendarStateRepository`, `LeagueRecord`, `CalendarStateRecord`,
  `StorageException`. E1 added migrations 2-4 and five more
  repository/record pairs — `TeamRepository`/`SqliteTeamRepository`,
  `PlayerRepository`/`SqlitePlayerRepository`, `RosterSlotRepository`/
  `SqliteRosterSlotRepository`, `ProspectPoolRepository`/
  `SqliteProspectPoolRepository`, `RivalryRepository`/
  `SqliteRivalryRepository` — plus their records (`TeamRecord`,
  `RosterSlotRecord`, `ProspectPoolEntryRecord`, `RivalryRecord`) and the new
  tables: `teams`, `players`, `skater_ratings`/`goalie_ratings`,
  `player_archetypes`, `player_traits`, `skater_tendencies`/
  `goalie_tendencies`, `player_ceilings`, `player_projections`,
  `roster_slots`, `prospect_pool`, `rivalries` (migrations 2-4 in
  `Migrations.java`). Repositories only — no business logic lives in storage.
- `event`, `params`, `seam` — three packages beyond doc 14's literal package list
  (`model`, `calendar`, `rng`, `storage`). They hold infrastructure for the
  extension seams doc 14 calls for, kept separate because they don't belong to any
  one domain package. Worth a specific review: is this the right home for them,
  or should they be folded into the existing packages as the engine grows?
  - `event` — `DomainEvent` (sealed: `DayAdvanced`, `PhaseChanged`), `EventBus`
    interface, `InMemoryEventBus`.
  - `params` — `ParamsException`, `ParamsVersion` (a version string plus a SHA-256
    hash computed over params-relative file paths and content, NUL-separated so
    no two distinct (path, content) pairs can collide), `LeagueRulesParams`
    (authored TOML), `BaseRatesParams` (fitted JSON — note that 2 of 24 real
    `shot_attempts_per_60` game states have a point estimate but no confidence
    range, and 2 have neither, because the Python D2c fit genuinely couldn't
    produce one for those rare states; not a bug, see
    `docs/reports/d2c-base-rates.md`), `Params`, and `ParamsLoader` — the single
    entry point (`ParamsLoader.load(Path paramsDir)`) the CLI calls exclusively;
    nothing outside this package touches tomlj or Jackson directly. E1 added 13
    more param records, all wired into the same `Params` record and loaded by
    the same `ParamsLoader`: `ArchetypeShapesParams`, `CompositeWeightsParams`,
    `OvrWeightsParams`, `TraitsParams`, `JerseyNumbersParams`,
    `RivalriesParams`, `DraftValueProxyParams`, `FaPoolParams`,
    `SizeSpreadParams`, `ArchetypeSharesParams`, `TendencyTiltsParams`,
    `DraftAgeTargetsParams`, `DemographicsParams`, `ConferenceDivisionsParams`,
    `ParodyNamesParams`, `RosterTemplatesParams`, `ProspectPoolsParams` (see
    the `params/` bullet in Planned modules below for the backing files).
  - `seam` — see "Extension seams" below.
  - `generate` and `model` — see "`generate` package — player generation and
    the Year 1 real-roster build" below.

`League` (root of the package) is the orchestrator, with two factories and one
time-advance method:
- `League.create(LeagueConfig, ParamsVersion, Connection, Clock)` — runs
  migrations, builds a fresh `LeagueCalendar` from the config's start date,
  derives `RngStreams` from the seed, writes the initial `league` and
  `calendar_state` rows, and returns the new `League`. It takes a `Clock`
  specifically so `created_at` is injectable and deterministic — the
  byte-identical-save determinism test (`LeagueDeterminismTest`) fixes the clock
  and seed, creates two saves, and asserts their SHA-256 hashes match.
- `League.open(Connection)` — runs migrations, reads back the `league` and
  `calendar_state` rows, and resumes the calendar and RNG streams from them. It
  takes no `Clock`: nothing it does needs a notion of "now".
- `league.advance(AdvanceTarget)` is the only way time moves. It delegates to
  `LeagueCalendar.advance`, then re-persists `calendar_state`.

End-to-end call flow for `create league --seed N --out file.sqlite`
(`engine/cli`'s `Main` -> `CreateLeagueCommand`): load params via
`ParamsLoader.load`, build a `LeagueConfig`, open a JDBC `Connection` to a new
SQLite file via `Database.open`, call `League.create(...)`, which runs
migrations and writes the first `league`/`calendar_state` rows. If anything
after the connection opens throws, `CreateLeagueCommand` deletes the
partially-written file rather than leave a broken save behind; it also refuses
to run at all if the target file already exists. `InspectCommand` is the
read-only counterpart: it refuses to touch a missing file, otherwise opens the
save and prints the `league` and `calendar_state` rows via `League.open`'s
underlying repositories.

E3 roster operations return emergency signees to the FA pool and persist the return when an injured IR player becomes eligible to play. The generated FA pool follows the roster-template F/D mix.

The calendar's `ROLLOVER` phase length is computed dynamically, not fixed like
the other 11 phases. The 11 fixed-length phases' day-counts don't sum to exactly
a calendar year, so a fixed `ROLLOVER` length would drift the start-of-season
date a little further every season. Instead `LeagueCalendar` anchors `ROLLOVER`
to end exactly on next season's start date (the same month/day the league was
created on, recurring each year), computing its length as the day gap between
the current date and that anchor. `League.open` reconstructs the anchor from the
saved league's original `start_date`, so resuming a save doesn't lose it.

One schema note: `calendar_state`'s date column is named `sim_date`, not
`current_date` — `CURRENT_DATE` is a reserved SQLite keyword.

### Extension seams (`com.hockeysim.engine.seam`, plus the `event`/`storage` packages)
Per doc 14's "Extension seams" table, each interface built in E0 enables a
specific future feature:
- `TeamController` (`chooseLines`, `chooseCallups`, `respondToTrade`,
  `chooseSignings`, `chooseDraftPick`, each over a `TeamView`) — enables a human
  GM or PvP (two humans each controlling a team).
- The trade proposal/outcome flow (`TradeProposal`, `AssetRef`, and the sealed
  `TradeOutcome`: `Accepted`/`Rejected`/`Countered`) — enables human-to-human
  trade negotiation instead of direct mutation.
- `LeagueRepository`/`CalendarStateRepository` — enable swapping SQLite for a
  hosted Postgres backend later without touching callers.
- `EventBus` (`DomainEvent`: `DayAdvanced`, `PhaseChanged`) — enables a news
  feed or websocket UI.
- The RNG derivation function in `RngStreams` — a pure function of
  `(masterSeed, subsystem, season)` with no shared state — enables fair replays
  (same seed, same outcomes, independent of call order).

`LineAssignment`, `CallupDecision`, `SigningDecision`, and `DraftPickDecision`
are currently empty placeholder records — pure extension-point types with no
implementation yet. There is no `TeamController` implementation (AI or human) in
E0; that's later work.

### `generate` package — player generation and the Year 1 real-roster build (done, E1)
Everything needed to turn real 2026-27 roster/prospect templates plus fitted
demographics into a full, byte-deterministic 32-team fictional-identity league
with no real player identities stored.

**Generation pipeline** (`com.hockeysim.engine.generate`):
- `PlayerGenerator` — the entry point for a single skater or goalie
  (`generateSkater`/`generateGoalie`): draws identity (name, nationality,
  birthplace, birth date, handedness, height/weight, secondary position),
  archetype blend, 24/12 ratings, traits, tendencies, hidden ceilings, draft
  info, and jersey number, then computes OVR. Takes optional forced inputs
  (archetype blend, draft info, projected potential, ceiling spread) so
  `SlotMatcher` can anchor a generated player to a real template/pool slot's
  known attributes without ever passing through a real name or ID.
- `SlotMatcher` — `matchRosterSlot`/`matchProspectSlot`: turns one real
  roster-template or prospect-pool slot (age, position, quality-tier proxy,
  archetype blend, draft year/round/pick where known) into a
  `PlayerGenerator` call with a jittered target OVR (`jitteredTargetOvr`,
  tier-midpoint +/- a clamped Gaussian jitter, bounded by the adjacent tiers).
  Prospect ages come from `draft_year` when known, else a uniform [19,21]
  fallback (decision 14); real draft year/round/pick are carried over
  verbatim, never fictionalized.
- `ProspectOvrSampler` — samples a prospect's current OVR and hidden
  projected-potential OVR from `draft_age_targets.toml`'s per-pick/age
  targets (doc 05's draft-slot shape), plus a ceiling-spread SD.
- `ActiveRosterSelector` (decision 17) — splits a team's generated roster into
  ACTIVE (23-man) vs RESERVE: guarantees at least 2 goalies and at least 7 D
  (each group's own top-OVR members, capped at that group's actual total —
  OTT's real 2026-27 template only has 6 D, so its ACTIVE D tops out at 6,
  not 7), then fills the rest by OVR regardless of position. Teams with fewer
  than 23 total players (e.g. VGK's 22-man real template) end up fully
  ACTIVE with zero RESERVE.
- `YearOneLeagueBuilder` — the top-level orchestrator `build(Connection,
  Params, int startSeason, RngStreams)`: saves all 32 teams (parody names,
  conference/division), then per team (processed in fixed sorted-abbrev
  order for readable logs, though each team's RNG stream is independently
  keyed by abbreviation so order doesn't affect output) slot-matches its
  roster template and prospect pool, resolves jersey-number conflicts
  (`resolveJerseyNumberConflicts`, highest-OVR claims a contested number
  first, proxying doc 07's "seniority" rule since contracts/tenure don't
  exist yet), persists roster/prospect rows, then builds a league-wide free
  agent pool (`buildFaPool`, tier-weighted OVR + age bands, no team/slot
  attachment) and seeds rivalries from `rivalries.toml`. Returns a
  `BuildSummary` (team/rostered/prospect/FA/rivalry counts) and runs the
  whole build inside one transaction (rollback on any failure).
- Samplers backing the above: `NameSampler`/`BirthplaceSampler` (weighted
  draws from `demographics.json`'s per-country name/birthplace frequency
  tables — never from a real template/pool name, which is what
  `NoRealIdentityLeakTest` checks), `HandednessSampler`, `SizeSampler`,
  `SecondaryPositionSampler`, `JerseyNumberAssigner`, `ArchetypeBlendSampler`
  (archetype shares from `archetype_shares.toml`), `RatingsGenerator` (an
  OVR-targeting convergence loop over `archetype_shapes.toml`/
  `composite_weights.toml`/`ovr_weights.toml`; occasional 1-3 point
  convergence misses at extreme targets are logged, not thrown — tracked as
  expected noise, not a correctness bug), `TraitsSampler` (relative-to-OVR,
  skip-missing, one-directional), `TendenciesSampler` (skater/goalie,
  tilted by `tendency_tilts.toml`), `CeilingsSampler` (per-group, age-aware,
  drives the real projected potential), `DraftInfoGenerator`,
  `GoalieZoneWeaknessSampler`.

**Model types** (`com.hockeysim.engine.model`, E1 additions): `GeneratedPlayer`
(identity + ratings + archetype blend + traits + tendencies + ceilings +
draft info + ovr), `PlayerIdentity`, `Position`/`PlayerGroup`/`Handedness`,
`Archetype`/`ArchetypeBlend`, `SkaterTier`/`GoalieTier`, `SkaterRatings`/
`GoalieRatings`/`RatingsSnapshot`, `SkaterComposites`/`GoalieComposites`,
`SkaterTendencies`/`GoalieTendencies`, `Traits`, `Ceilings`, `Ovr`,
`RosterStatus` (ACTIVE/RESERVE).

**Determinism and RNG**: `RngStreams` (E0) gained a keyed per-subsystem stream
overload (`stream(Subsystem, season, String discriminator)`, decision 18) so
each team's roster, each team's prospect pool, and the FA pool each draw from
their own independent, order-independent stream — `"team:" + abbrev`,
`"pool:" + abbrev`, and `"fa"` — all derived as a pure function of
`(masterSeed, subsystem, season, discriminator)`. `YearOneLeagueBuilder.build`
called twice with the same seed and params produces byte-identical SQLite
files (`YearOneLeagueBuilderDeterminismTest`).

**CLI**: `create league` now wires `YearOneLeagueBuilder.build` in after
`League.create`, printing the `BuildSummary` line (team/rostered/prospect/
FA/rivalry counts). `InspectCommand` gained `team`/`roster`/`player`/`league`
subcommands to read back the generated league.

### `sim` and `ops` packages — game simulation and regular-season runner (E2)
- `sim/DefaultGameEngine` runs the game loop in segments bounded by per-player
  shift clocks, penalty expiry, stoppages and period time. It owns manpower and
  deployment refresh, the shot/goal chain, events, injuries, goalie pulls,
  overtime and shootout. `sim/GameResult` carries chronological goal events,
  scoring summary, game stats and Three Stars; `ThreeStarSelector` applies
  documented weights and stable player-ID tie breaks.
- `sim` models split responsibilities: `D2cAttemptVolumeModel`,
  `AdjustedAttemptOutcomeModel`, `D2cDangerTierModel`, `D2cGoalModel`,
  `D2cFaceoffModel`, `D2cPenaltyModel`, `EmptyNetModel`, `GoalieFormModel`,
  `InGameInjuryModel`, and `OtherEventModel`. Shot selection and scoring
  attribution live in `sim/shots` (`WeightedShooterSelector`,
  `D2cScoringAttributionModel`, rebound and shot-type samplers).
- `sim/penalties/PenaltyBox` stores active and queued penalties with per-penalty
  clocks, stable simultaneous-expiry ordering, coincidental minors, 5v3/3v5,
  queued penalties, double-minor halves, and PP-goal cancellation of minors.
- `sim/deployment/ShiftClock` and `SeparateShiftClocks` provide per-player
  clocks. A manpower change leaves a player's shift running; the shift count
  advances when that player leaves. `DefaultGameEngine` rotates fitted PP1/PP2
  units and two defensive-rating PK units on their respective clock expiries.
- `ops/SeasonScheduleGenerator` builds the 84-game, 1,344-row league schedule
  from aligned teams and `SeasonScheduleParams`. The same params file owns the
  recurring calendar, blocked windows, weekday/start-slot targets, matchup
  matrix, and back-to-back bounds. `SeasonScheduleValidator` checks exact
  matchups, rest, date, home/away, weekday, and trip invariants.
- Schedule rows persist via `ScheduleRepository.saveSeasonIfAbsent`. Reopening
  a save confirms the stored schedule exactly matches the deterministic
  schedule implied by its seed, alignment, and params; it does not overwrite a
  different existing season schedule.
- `RegularSeasonRunner` gathers one date's games in game-ID order, simulates
  them on a fixed-size pool by default (or sequentially with `--sequential`),
  then writes the result batch atomically in game-ID order before publishing
  `GameFinal` events in that same order. `League.advance` accepts an injected
  day handler and processes the date batch before publishing `DayAdvanced` and
  checkpointing that date.
- `StandingsService` recomputes W-L-OTL, points, L10, and the authored E3
  tiebreak order from persisted game results. It does not duplicate results in
  a mutable standings table.
- `GoalieStartPolicy` uses keyed schedule-aware rest decisions. Resume workload
  is rebuilt from saved goalie game rows over the configured recent window.
  Authored settings use an 80% backup choice on the second B2B game, a 3-start
  rolling workload trigger, and an 18% random rest chance; top goalie usage is
  reported against the 55–65 target. A provisional goalie fatigue logit is
  labelled for D3 fitting.
- `DailyRosterOperations` persists injury durations, IR transitions, and
  emergency signings through repositories. Emergency candidates come from the
  explicit free-agent pool and use a one-year league-minimum placeholder deal.
  Injury duration bands are authored placeholders pending the D2 fit and E4.
- `SeasonStatsService` recomputes goal and goalie-decision totals from saved
  regular-season rows. Shootout display scores are excluded from normal goal
  line reconciliation.
- `PlayoffSeriesService` seeds the divisional/wild-card bracket, schedules
  best-of-seven series with playoff overtime, and persists results through the
  shared schedule/game repositories.
- `SeasonHealthService` checks schedule counts and dates, result completion,
  stat reconciliation, roster/IR state, goalie start counts/workload and
  playoff completion. CLI `report season-health file.sqlite` emits stable JSON
  with standings and the full series bracket, plus a readable status line.
- Migration 6 adds the remaining skater, goalie, and team per-game component
  columns. SQLite repositories persist these fields and stable shot-type maps.
- CLI `simulate season file.sqlite [--params params] [--report-only]
  [--sequential]` advances a fresh league through its generated regular-season
  calendar against saved roster ratings and prints a D2c
  calibration table, danger shares, TOI/shift means, season digest, leaders,
  and standings. `--report-only` skips the throwing calibration gate while
  retaining the metrics and report. `--sequential` forces the date runner into
  sequential mode; parallel mode is default. `RosterTeamController` selects by
  position-specific shot-generation, defensive, and goalie-zone ratings; it
  does not rank lines by OVR. The `report season-health` command provides the
  persisted season review output.
- Final fresh report-only runs for seed 42 and seed 123456 each completed
  1,344 games. Each log records the source commit and a distinct canonical
  season-result SHA-256 digest. Goals/game, PP%, PP1/PP2 shares, F/D shift
  means, PK shift lengths, and top PK minutes are within the E2 report bands;
  OT, the seed-42 shootout rate, EV rank shares, top-D points and high-end P/60
  remain D3 calibration work.
- `:core:calibrationReport` is the separate long calibration-report task;
  ordinary `build` keeps only the roughly 50-game smoke test. Fresh report-only
  runs use `engine/run-fresh-season.ps1`, which runs `:cli:installDist` and
  records the source commit and result digest in each log.

## Planned modules

| Module | Stack | Status | Notes |
|---|---|---|---|
| `engine/core` + `engine/cli` | Java 21, Gradle | Done, E0 + E1 + E2 | See above |
| `engine/api/` | Spring Boot 4, Gradle | Done, A1 | Same-JVM engine API; safe local save discovery/open; read-only viewer APIs; per-league background sim owner with progress polling; serves Vite assets in the boot jar |
| `web/` | Vite + React + TypeScript | Done, A1 | League picker/create, standings, schedule/results, game summaries, roster/player pages, sim controls; Vitest components and Playwright single-process smoke |
| `params/` | JSON/TOML | Fitted and E2 tuned | `authored/` has league, roster-generation and save-zone settings; `fitted/` has D2c base rates and D2d player/roster inputs; `tuned/gameplay.toml` holds the E2 final offsets and deployment/high-end values. Calibration automation remains D3 work. |

## Build ownership and extension seams

All of the above is built modularly, phase by phase, with each phase self-contained and tested before the next begins. Future features (for example a PvP mode) plug into the extension seams described in docs/14.
(doc 15), with a review checkpoint after each phase. Module boundaries follow the
engine package layout above; cross-module access goes through small interfaces —
notably the extension seams defined in doc 14 (`TeamController`, a trade
proposal/accept/reject flow, repository interfaces over storage, `league.advance`
as the only time-advance entry point, and domain events) — so that Samay's future
features (e.g. a PvP mode) plug in without rewrites. Full detail in doc 16.
