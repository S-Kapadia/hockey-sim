# E3 Task 6: `League.advance` Daily Game Batches

Date: 2026-12-23  
Status: complete; review stop 2 reached.

## Changes

- Added injectable `DayAdvanceHandler` to `League.create/open`. `League.advance` now invokes it after each date transition and checkpoints `calendar_state` after the handler succeeds.
- `RegularSeasonDayAdvanceHandler` feeds each date to `RegularSeasonRunner`. Game finals publish before the calendar's `DayAdvanced` event; phase/date state has already been updated for that day.
- `RegularSeasonRunner` defaults to a fixed-size worker pool. Each task is a pure keyed game simulation using stable game ID. `--sequential` bypasses the pool. Results are collected, sorted by game ID, then written as one atomic date transaction and published in the same order.
- `GameResultWriter.writeBatch` validates a single date and unique game IDs and rolls back the entire date if any game persistence fails.
- `create league` now starts preseason 14 days before the params-defined last Tuesday in September. The regular-season phase spans the authored 193-day date offset, through April 10 for 2026–27.
- CLI `simulate season` advances the calendar through `League.advance`; `--sequential` is the forced sequential mode.

## Verification

- Focused core tests passed: `LeagueDailyAdvanceTest`, `RegularSeasonRunnerTest`, `ParallelRegularSeasonRunnerTest`, `GameStorageTest`, and `LeagueCalendarTest`.
- The full-season cross-process test launches two fresh saves in independent JVMs, simulates one with default parallel mode and one with `--sequential`, and compares every persisted table except wall-clock `league.created_at`. It also asserts 1,344 schedule and game rows. Both the full-season comparison and the pre-existing cross-process league creation test passed.
- Cross-process test class runtime was 43.2 seconds total; this includes two league creates and both season runs, so it is not used as the task 12 single-season benchmark.
- Full `./gradlew build` is the final check before task 6 commit.

## Determinism and recovery

Games use stable game IDs and keyed per-game RNG. The worker pool never updates league state. A date's persisted game rows are committed atomically in game-ID order before events are published. If a handler fails, `LeagueCalendar` restores its prior in-memory date/phase; if result persistence had already committed, a retry deterministically rewrites that date before checkpointing.

## Current boundaries

Standings remain a pure recomputation from persisted results (no resume cache table yet). Playoffs and later daily operations are not wired at this checkpoint. The schedule currently places all 16 games on each of 84 shared team dates; see the task 3 report for that realism tradeoff.
