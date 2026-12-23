# E3 Task 2: Season Schedule Parameters

Date: 2026-12-23  
Status: complete.

## Changes

- Added `SeasonScheduleParams` and wired it through `Params`/`ParamsLoader`; `season_schedule.toml` participates in the params SHA-256 hash.
- Authored the recurring start rule (`last_tuesday_of_september`), 84-game season, 193-day end offset, 40-day trade deadline, and playoff-start offset.
- Authored the opponent game counts, 12–16 target back-to-back band with an 18 hard maximum, no 3-in-3, max seven-game trips/stands, weekday shares and ±0.03 tolerance, and afternoon/evening shares.
- Added date windows for Dec 23–25 holiday pause, Feb 4–7 midseason pause, an off-by-default February Olympic window, and the Dec 26–Jan 5 WJC event window. The WJC entry is explicitly non-blocking for NHL games.
- `blockedGameRanges(seasonStart)` returns only enabled windows with `blocks_nhl_games=true`; cross-calendar-year windows resolve from the supplied season start date. The schedule generator in task 3 must consume this API and must not define calendar blocks itself.
- Added provisional goalie settings: 80% backup start probability on B2Bs, 4 starts in 6 days workload threshold, 8% random rest, 55–65 top-starter target starts, and −0.05 goalie fatigue logit shift marked for D3 fitting.
- No migration was needed.

## Verification

- Focused parameter tests passed, covering authored values, recurring/cross-year window resolution, disabled Olympic window, non-blocking WJC window, stable weekday/start-slot values, and rejection of a B2B hard max above 18.
- Full `./gradlew build` passed.
- Build emitted the known Java native-access warning for SQLite JDBC; the AGENTS.md-listed Gradle `--enable-native-access=ALL-UNNAMED` follow-up remains separate.

## Review note

Weekday and start-slot target proportions were authored as reasonable starting targets because the rules specify target shape and tolerance but not exact proportions. They are exposed in params so later review or calibration can adjust them without schedule-generator edits.
