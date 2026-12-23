# E3 Task 3: Deterministic Schedule Generator

Date: 2026-12-23  
Status: complete.

## Changes

- Replaced `PlaceholderSchedule` with `SeasonScheduleGenerator` and introduced `SeasonTeam` alignment input.
- Generates 84 perfect-match rounds from the configured four divisions/two conferences, yielding 1,344 games with the exact 4/3/2 opponent counts and authored home/away balances.
- Derives the season start from the authored last-Tuesday-of-September rule and the end from the authored day offset. The generator gets active blocked windows only from `SeasonScheduleParams.blockedGameRanges(seasonStart)`; there are no holiday/Olympic/WJC dates in generator code.
- Assigns game dates across the full authored calendar window, with 14 back-to-back transitions, no 3-in-3, weekday shares inside the authored ±3-point tolerance, and deterministic date-search retries.
- Uses a keyed `SCHEDULE` stream for date search, round ordering, and each start slot. Teams, divisions, conferences, matchups, rounds, and output rows are stably ordered.
- `SeasonScheduleValidator` checks 84 appearances/team, 42 home/team, pair matrices/home counts, daily participant uniqueness, blocked dates, date bounds, 12–18 B2Bs, no 3-in-3, seven-game trip/stand limit, and weekday share tolerance.

## Verification

- `SeasonScheduleGeneratorTest` passed: 1,344 games, 84 scheduled dates, end date April 10, 2027, deterministic repeat equality, and 14 B2Bs/team. The validator additionally checks exact matchup counts and all hard schedule constraints.
- Focused command: `./gradlew :core:test --tests com.hockeysim.engine.ops.SeasonScheduleGeneratorTest`.

## Known shape to review

Each generated round currently puts all 32 teams on the same date (16 games/day) so every team shares the same 84 game dates and B2B count. This keeps the match matrix and rest invariants simple and deterministic, but is a coarse date-density approximation. Review this shape against the intended level of NHL realism before task 4 locks generation into saves.
