# E3 Task 4: Schedule Persistence

Date: 2026-12-23  
Status: complete.

## Changes

- Added `ScheduleRepository.saveSeasonIfAbsent(season, games)` and an atomic SQLite implementation.
- The method inserts the generated season only when no rows exist. If rows already exist, they must exactly equal the deterministic ordered schedule; a mismatch fails instead of rewriting history.
- The CLI now generates the expected schedule from saved team alignment, params, and league seed on each invocation, then asks the repository to confirm or persist it. This catches params/seed drift after reopen.
- No schema migration was needed.

## Verification

- `GameStorageTest` covers first write, identical repeat, database close/reopen, mismatch rejection, rollback-preserved prior rows, and restoration of auto-commit.
- `RegularSeasonRunnerTest` compiles and passes with the expanded schedule repository seam.
- Focused command: `./gradlew :core:test --tests com.hockeysim.engine.storage.GameStorageTest --tests com.hockeysim.engine.ops.RegularSeasonRunnerTest`.
- Full build is the final check before task 4 commit.
