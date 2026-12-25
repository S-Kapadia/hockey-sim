# E3 Performance Baseline

Date: 2026-12-23  
Status: completed; the original task 1 baseline is preserved below, with task 13 full-season evidence added.

## Measurement

Command (from `engine/`):

```powershell
$env:GRADLE_USER_HOME = (Resolve-Path ..\.gradle).Path
.\gradlew.bat :core:test --tests com.hockeysim.engine.sim.GameSimulationBenchmarkTest
```

The opt-in JUnit benchmark loads the current params, warms the game engine with 50 games, then times 500 calls to `DefaultGameEngine.simulate` using deterministic synthetic 4-line/3-pair controllers and a fixed seed. This measures engine simulation cost without SQLite persistence, schedule generation, real-roster rating providers, JVM startup, or playoffs. It is a repeatable baseline for later same-harness comparisons, not a full-season wall-clock result.

## Baseline result

- Runtime: Java 24.0.2, HotSpot 64-bit; Windows 11 amd64; 22 reported processors.
- Mean: **7.636 ms/game** (131.0 games/second).
- Median: **7.203 ms/game**.
- p95: **11.095 ms/game**.
- Measured sample: 500 games after 50 warmup games; test elapsed about 5.7 seconds.
- Result included 3,811 regulation/OT goals across warmup and timed samples; all test assertions passed.

At this measured mean, 1,344 regular-season games project to 10.26 seconds of game simulation. Allowing up to 105 playoff games projects to 11.06 seconds. The full-season target should be **20 seconds** on a documented reference machine, leaving roughly 9 seconds for schedule generation, roster operations, stats, and SQLite checkpointing. The **30-second fallback ceiling** is reserved if storage or integration adds substantial cost; the under-one-second roadmap target is not supported by this measurement.

## Limitations and next measurement

The synthetic controller fixture isolates the existing game engine and makes the number easy to reproduce; it does not include roster-backed ratings or persistence. At task 13, repeat this harness and measure fresh complete seasons separately, reporting cold and warmed runs, component timings, and memory. Keep the baseline result above unchanged so later performance changes remain comparable.


## Task 13 â€” Full Season Evidence

The same opt-in 50-warmup/500-measured game benchmark was repeated after E3. The synthetic fixture is unchanged; full-season numbers use real Year 1 ratings and fresh saves with seed 88023.

- Per-game before: mean 7.636 ms, median 7.203 ms, p95 11.095 ms.
- Per-game after: mean 6.525 ms, median 5.975 ms, p95 9.982 ms (153.3 games/s).
- Environment: Java 24.0.2, Windows 11 amd64, 22 available processors, 31.4 GiB RAM.
- All five fresh saves produced digest `c38dd88b0929dc371f931348a558f85cc28908309084faa304abee922547b4b4`.

Each end-to-end sample includes real-roster league creation, schedule generation/persistence, `League.advance` through all regular and playoff dates, game writes, stat reconciliation, and the CLI summary output. The pipeline column excludes summary formatting after season advance. First run per mode is the cold sample; later samples reuse warmed OS/JVM file caches, but each uses a fresh process and save.

| Run | Mode | Create (s) | Schedule prep (s) | Regular sim (s) | Playoff sim (s) | Game writes (s) | Advance total (s) | Pipeline (s) | CLI end-to-end (s) |
|:---|:---|---:|---:|---:|---:|---:|---:|---:|---:|
| par-1 | parallel | 2.012 | 4.650 | 2.998 | 0.294 | 2.243 | 12.529 | 19.191 | 38.160 |
| par-2 | parallel | 2.019 | 4.645 | 4.583 | 0.543 | 2.603 | 15.228 | 21.892 | 40.591 |
| par-3 | parallel | 2.219 | 4.466 | 3.158 | 0.249 | 2.296 | 13.099 | 19.784 | 38.319 |
| seq-1 | sequential | 2.073 | 4.127 | 11.365 | 0.696 | 2.596 | 21.461 | 27.661 | 45.663 |
| seq-2 | sequential | 2.239 | 4.243 | 11.778 | 0.732 | 2.520 | 21.756 | 28.238 | 46.682 |

Across all five runs, end-to-end median/p95 were 40.59/46.68 seconds. Parallel median was 38.32 seconds; sequential median was 46.17 seconds.
Pipeline median (create + schedule prep + advance) was 19.78 seconds parallel and 27.95 seconds sequential. Parallel meets the 20-second target; sequential misses 20 but stays under the 30-second fallback. Full CLI end-to-end includes 6â€“7 seconds of summary formatting, so its wall time remains above the 30-second ceiling.

Median component costs (parallel / sequential): schedule prepare 4.65 / 4.19 s; regular game simulation 3.16 / 11.57 s; playoff simulation 0.29 / 0.71 s; SQLite game writes 2.30 / 2.56 s; stats reconciliation 0.03 / 0.03 s. `League.advance` total was 13.10 / 21.61 s.

The authored schedule currently plays 16 games on each of 84 common game dates; the timing includes the full playoff run (92 games for this seed).

## E3 closeout CLI measurement

The closeout run used seed `20260505`, the 500-skater/40-goalie template-mix FA pool, Java 24.0.2, Windows 11, and the 22-worker parallel runner. The original reported params/open and report stages were 9.0s and 7.1s. After lazy loading demographics, real-player names, roster templates, and prospect pools, and moving season summary/digest work to SQL, the observed stages were 2.820s and 5.321s. The report stage includes buffered output and the existing detailed per-player diagnostic report.

| Stage | Before | After |
|:---|---:|---:|
| Params/open | 9.0s | 2.820s |
| Report build/output | 7.1s | 5.321s |

The same observed end-to-end sample also measured schedule preparation at 11.157s and `League.advance` at 18.633s (game simulation 8.877s, persistence 2.047s, roster operations 2.377s, playoff simulation 1.327s, other 4.006s). This puts the measured CLI pipeline at about 37.9s, so the requested under-20s total is not met on this sample. Schedule generation and advance now dominate. A warmer run earlier in the same session measured schedule 6.800s and advance 8.529s; adding params/open at 1.537s and report at 10.154s gives 27.020s. The full CLI target remains unmet.

## Five-run warm-JVM follow-up

Five fresh saves (seeds `20260510`–`20260514`) were created and simulated in one
JVM with the parallel runner, 22 workers, and AC power connected. Every run's
daily active-roster history peaked at 23; none exceeded the limit. The JVM
remained in the machine's Silent power scheme, and timings varied widely, so
these are machine observations rather than a stable hardware baseline.

| Stage | Median |
|:---|---:|
| Schedule preparation | 5.874s |
| Game simulation | 17.281s |
| Game persistence | 1.346s |
| Roster operations | 1.070s |
| Playoffs | 0.579s |
| Other league advance work | 2.733s |
| **League advance total** | **23.006s** |
| Report build/output | 2.112s |
| Params/open | 0.149s |

The five advance totals were 50.781, 23.006, 19.531, 17.059, and 30.199
seconds. Their spread reflects substantial run-to-run system variance. A prior
powered five-run sample before the active-signing lookup change had a 7.051s
advance median; the later sample above does not support claiming that as a
repeatable result.

Profiling found emergency returns queried `isEmergencySigning` for each roster
slot. The runner now loads active emergency-signing IDs once and updates that
set on sign/return. Median emergency-release work fell from 0.306s to 0.034s
between the powered samples. The runner also caches IR membership and consumes
same-day injury events from the completed game batch, avoiding daily IR and
injury-result queries. In the final sample those query stages measured 0.000s
per season; the one-time IR lookup was below 0.001s. Roster operations remain
far below the 23.006s advance median, where game simulation dominated at
17.281s. The CLI under-20s target remains a follow-up.
