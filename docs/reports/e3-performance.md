# E3 Performance Baseline

Date: 2026-12-23  
Status: task 1 baseline; before E3 orchestration or schedule changes.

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
