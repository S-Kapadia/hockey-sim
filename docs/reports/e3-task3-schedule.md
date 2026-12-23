# E3 Task 3: Deterministic Schedule Generator

Date: 2026-12-23  
Status: complete after stop 2 schedule-shape revision.

## Implementation

- Builds 1,344 matrix games first, with the 84-game home/away matchup matrix fixed.
- Places games on the calendar using authored weekday quotas and team game-count pacing, then applies keyed-RNG local repair. A move checks 12–16 candidate dates and scores only the two affected teams and two daily totals; a small portion of moves are swaps. The repair uses a 4.5-second time budget and fails with the remaining hard-rule counts and affected team IDs.
- `SCHEDULE` RNG stream key: `schedule-fill-repair`. Matchup order, team ids and final output ordering are stable. Start slots retain per-game keyed streams.
- The generator gets blocked ranges only from `SeasonScheduleParams.blockedGameRanges(seasonStart)`.
- `SeasonScheduleValidator` checks matchup counts and home balance, blocked dates, unique team dates, no 3-in-3, 12–18 back-to-backs, trips and home stands no longer than 7, weekday shares within 3 percentage points, and date bounds.

## Measured schedule

Seed: `88123`, synthetic 32-team alignment, 2026–27 calendar.

- Game dates: 187.
- Daily game count histogram (`games per date: number of dates`): `{3:1, 4:46, 5:31, 6:4, 7:11, 8:13, 9:29, 10:36, 11:16}`.
- Weekday shares (Sunday through Saturday): `9.3%, 8.9%, 19.3%, 8.1%, 18.7%, 14.4%, 21.3%`. Authored targets are `9%, 8%, 19%, 8%, 19%, 15%, 22%`; all are within 3 points.
- Back-to-backs per team: 14–16.
- Largest games-played gap at quarter-season calendar cutoffs: 6 games on Nov 14; 8 games on Jan 3; 6 games on Feb 22.
- Longest road trip: 7 games. Longest home stand: 7 games.
- Repair budget: fixed at 105,000 keyed moves (never wall-clock terminated). A focused run evaluated 1,469,954 candidate dates in 3,949 ms; full generation including pacing and validation took 4,035 ms. A second run from a separate executor thread produced the identical ordered schedule.
- Soft D3 follow-up: the generated daily count range is 3–11, while NHL nights can range from 1–16. Calibration should add some 1–2 game nights and a few 12+ game nights (including a possible final day) while retaining weekday shares and team constraints.

## Verification

- `SeasonScheduleGeneratorTest` passes with repeat-equal schedules and validates the matrix, date spread, daily team uniqueness, no 3-in-3, back-to-back maximum, blocked dates, and slot values.
- Command: `./gradlew :core:test --tests com.hockeysim.engine.ops.SeasonScheduleGeneratorTest` from `engine/`.
