# E3 Task 5: Standings

Date: 2026-12-23  
Status: complete.

## Changes

- Added `GameRepository.findSeason`, which loads completed results by joining persisted game rows to their scheduled season and returns date/game-ID order.
- Added `StandingsService` and immutable `TeamStanding` for W-L-OTL, points, GP, regulation wins, ROW, total wins, goals for/against, goal differential, and L10. Shootout goals do not affect goals-for/differential, and shootout wins count only as total wins.
- Standings are recomputed from persisted game results; no redundant standings table or migration was added.
- Implemented the supplied tiebreak sequence and a final stable team-ID key. For equal primary records, H2H points are aggregated among the tied group. For an odd pair series, the latest scheduled home game of the team with the extra home date is excluded, providing a deterministic interpretation of “the extra home game.”
- Streak tracking is absent.

## Verification

- `StandingsServiceTest` covers regulation/OT/SO accounting, L10, fewer games played, RW then ROW then total wins, and odd-series extra-home-game exclusion before goal differential.
- `GameStorageTest` verifies completed-game season queries.
- Focused command: `./gradlew :core:test --tests com.hockeysim.engine.ops.StandingsServiceTest --tests com.hockeysim.engine.storage.GameStorageTest`.
- Full build is the final check before task 5 commit.

## Decision recorded

The rule says to remove “the extra home game” in an odd series but does not identify which of the two home dates. The implementation removes the later scheduled home game for the team with two home dates. This is deterministic and leaves one home/one away result for that opponent pair.
