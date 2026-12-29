# D3 line, goals, and star calibration

The WIP calibration used full 2026-27 seasons from fixed league saves. Attempt
volume candidates were evaluated on seed 42, and the best three were rerun on
seeds 42 and 123456. Line rates are regular-season 5v5 unit shot rates, weighted
by each unit's recorded TOI. The line gate is +/-1.5 shots per 60 for each of
SF and SA in the two-seed mean.

## Selected gameplay values

| Parameter | Selected value | Search |
|---|---:|---|
| `attempt_offence_coefficient` | 0.060 | 3 values |
| `attempt_defence_coefficient` | 0.040 | 3 values |
| `attempt_volume_multiplier` | 0.960 | 3 values |
| `matchup_strength` | 0.25 | 3 values |
| `goal_logit_bias` | 0.080 | 3 values |
| `power_play_goal_logit_bias` | 0.000 | 3 values |
| `goal_shooter_high_end_coefficient` | 0.020 retained | star gate failed |
| `shooter_high_end_scale` | 0.44 retained | star gate failed |

The line search tested all 81 combinations on seed 42. Its top three differed
only in `matchup_strength` (0.25, 0.50, 0.75); they produced identical line
scores and shot rates. The two-seed mean of the selected candidate passes all 14
line values. Individual-seed F1 SF misses were -1.546 and -1.649, so the result
passes the requested band on the two-seed mean only.

The line search plus top-three verification took 4,642.6 seconds (77 minutes
23 seconds). The complete attempt, bias, and star searches took about 106 minutes.

## Selected two-seed 5v5 line table

Rates are shots per 60. Deltas are selected-candidate two-seed mean minus the
Reality target.

| Unit | Reality SF/SA | Seed 42 SF/SA | Seed 123456 SF/SA | Mean SF/SA | SF/SA delta |
|---|---:|---:|---:|---:|---:|
| F1 | 31.249 / 28.029 | 29.72 / 28.32 | 29.82 / 28.36 | 29.771 / 28.339 | -1.478 / +0.310 |
| F2 | 30.031 / 28.410 | 28.89 / 28.78 | 28.53 / 28.50 | 28.708 / 28.642 | -1.323 / +0.232 |
| F3 | 28.705 / 28.217 | 27.34 / 28.05 | 27.77 / 28.38 | 27.555 / 28.216 | -1.150 / -0.001 |
| F4 | 26.977 / 28.319 | 27.38 / 28.80 | 27.32 / 28.87 | 27.352 / 28.838 | +0.375 / +0.519 |
| D1 | 28.582 / 28.017 | 29.12 / 28.07 | 29.42 / 28.11 | 29.273 / 28.087 | +0.691 / +0.070 |
| D2 | 28.477 / 28.654 | 28.49 / 28.63 | 27.97 / 28.56 | 28.232 / 28.594 | -0.245 / -0.060 |
| D3 | 27.681 / 28.756 | 27.65 / 28.79 | 27.99 / 28.92 | 27.817 / 28.856 | +0.136 / +0.100 |

The three verified candidates were:

| Offence | Defence | Volume | Matchup | Seed 42 score | Seed 123456 score |
|---:|---:|---:|---:|---:|---:|
| 0.060 | 0.040 | 0.960 | 0.25 | 6.5496 | 7.3228 |
| 0.060 | 0.040 | 0.960 | 0.50 | 6.5496 | 7.3228 |
| 0.060 | 0.040 | 0.960 | 0.75 | 6.5496 | 7.3228 |

## Goals/game and PP

The bias search evaluated nine pairs on seed 42 and reran its top three on both
seeds. The selected two-seed mean passes the goals/game +/-10% band and the
fitted PP conversion range. Seed 123456 PP is above the fitted range, while the
two-seed mean remains inside it.

| Metric | Target/range | Seed 42 | Seed 123456 | Mean | Mean gate |
|---|---:|---:|---:|---:|:---:|
| Goals/game | 6.10458, +/-10% | 6.09597 | 6.23104 | 6.16351 | Pass |
| PP conversion | 0.21276, 0.19829-0.22194 | 0.21348 | 0.22722 | 0.22035 | Pass |

## Star gates

The star sweep evaluated nine pairs of `goal_shooter_high_end_coefficient` and
`shooter_high_end_scale`, then reran the top three on both seeds. No candidate
passed all star gates and preserved the prior line/PP gates. The best star-score
candidate was 0.12 and 0.84; it is not applied to `gameplay.toml`.

| Gate | Target | Seed 42 | Seed 123456 | Mean | Result |
|---|---:|---:|---:|---:|:---:|
| Points rank 1 | 142.14 +/-10% | 141 | 140 | 140.5 | Pass |
| Points rank 5 | 114.48 +/-10% | 127 | 126 | 126.5 | Fail |
| Points rank 10 | 103.32 +/-10% | 114 | 118 | 116.0 | Fail |
| Points rank 25 | 88.33 +/-10% | 96 | 99 | 97.5 | Fail |
| Points rank 50 | 76.43 +/-10% | 77 | 83 | 80.0 | Pass |
| Players at 100+ points | 12.29 +/-10% | 22 | 24 | 23.0 | Fail |
| Top-1 points/60 | 4.757 +/-10% | 6.296 | 5.836 | 6.066 | Fail |
| Top-5 mean points/60 | 4.309 +/-10% | 5.028 | 4.918 | 4.973 | Fail |
| Highest-OVR forward rank | Top 3 | 5 | 3 | 4 | Fail |
| Top defenseman points | 91.83 +/-10% | 102 | 94 | 98.0 | Pass |

That candidate also moved mean PP conversion to 0.22482, above the fitted upper
bound 0.22194, and moved mean F1 SF to 29.743, just outside the -1.5 line band.
The search stopped at this failed gate and retained the step-2 biases and the
step-1 attempt values.

## Harness and raw results

The early deterministic D3 harness is [attempt_volume_grid.mjs](../../tooling/calibration/attempt_volume_grid.mjs).
It runs the 81-point line grid, the bias grid (`--step2-only`), and the star
grid (`--step3-only`). Raw logs and JSON results are under
`data/calibration/attempt-volume-grid/` and are gitignored.
