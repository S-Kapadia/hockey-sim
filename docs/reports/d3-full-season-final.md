# D3 full-season calibration check

Final authored settings were run for full 84-game regular seasons with seeds 42 and 123456. Values below are the arithmetic mean of those two runs. Point, forward production, hit, and PIM ranks are normalized to 84 games per player. Reality targets are from `params/fitted/base_rates.json`.

## Full target table

| Metric | Reality target | Seed 42 | Seed 123456 | Two-seed mean | Mean delta | Within 10% |
|---|---:|---:|---:|---:|---:|:---:|
| Points rank 1 | 142.14 | 109 | 117 | 113.00 | -20.5% | No |
| Points rank 5 | 114.48 | 98 | 98 | 98.00 | -14.4% | No |
| Points rank 10 | 103.32 | 94 | 91 | 92.50 | -10.5% | No |
| Points rank 25 | 88.33 | 79 | 80 | 79.50 | -10.0% | Yes, edge |
| Points rank 50 | 76.43 | 68 | 70 | 69.00 | -9.7% | Yes |
| Players with 100+ points | 12.29 | 3 | 3 | 3.00 | -75.6% | No |
| Forward goals rank 1 | 64.28 | 59.68 | 65.78 | 62.73 | -2.4% | Yes |
| Forward goals rank 5 | 49.48 | 48.00 | 55.00 | 51.50 | +4.1% | Yes |
| Forward goals rank 10 | 44.60 | 43.00 | 45.07 | 44.04 | -1.3% | Yes |
| Forward goals rank 25 | 37.94 | 35.85 | 36.00 | 35.93 | -5.3% | Yes |
| Forward goals rank 50 | 32.21 | 30.00 | 31.00 | 30.50 | -5.3% | Yes |
| Forward assists rank 1 | 95.46 | 68.00 | 67.20 | 67.60 | -29.2% | No |
| Forward assists rank 5 | 74.37 | 57.75 | 62.73 | 60.24 | -19.0% | No |
| Forward assists rank 10 | 65.25 | 56.00 | 58.00 | 57.00 | -12.6% | No |
| Forward assists rank 25 | 52.93 | 48.00 | 49.54 | 48.77 | -7.9% | Yes |
| Forward assists rank 50 | 43.88 | 41.00 | 43.00 | 42.00 | -4.3% | Yes |
| Forward shots rank 1 | 386.97 | 396.00 | 403.81 | 399.91 | +3.3% | Yes |
| Forward shots rank 10 | 302.76 | 301.00 | 304.00 | 302.50 | -0.1% | Yes |
| Forward shots rank 50 | 231.99 | 228.48 | 230.22 | 229.35 | -1.1% | Yes |
| Forward shooting percentage, 150+ shots, maximum | 0.21749 | 0.2153 | 0.1948 | 0.20505 | -5.7% | Yes |
| Forward shooting percentage, 150+ shots, p90 | 0.17411 | 0.1558 | 0.1667 | 0.16125 | -7.4% | Yes |
| Forward shooting percentage, 150+ shots, median | 0.12787 | 0.1188 | 0.1244 | 0.12160 | -4.9% | Yes |
| 50-goal forwards | 3.20 | 4 | 6 | 5.00 | +56.3% | No |
| Forward assists per goal | 1.35529 | 1.3444 | 1.3546 | 1.34950 | -0.4% | Yes |
| Defense assists per goal | 3.60603 | 3.5252 | 3.4973 | 3.51125 | -2.6% | Yes |
| Hits rank 1 | 408.50 | 404.92 | 376.44 | 390.68 | -4.4% | Yes |
| Hits rank 10 | 290.77 | 278.00 | 307.00 | 292.50 | +0.6% | Yes |
| Hits rank 50 | 207.55 | 212.00 | 209.49 | 210.75 | +1.5% | Yes |
| PIM rank 1 | 184.57 | 196.00 | 168.00 | 182.00 | -1.4% | Yes |
| PIM rank 10 | 125.20 | 139.32 | 115.37 | 127.35 | +1.7% | Yes |
| PIM rank 50 | 77.44 | 81.95 | 80.00 | 80.98 | +4.6% | Yes |
| Fights per game | 0.23102 | 0.2478 | 0.2143 | 0.23105 | +0.0% | Yes |
| Goals per game, both teams | 6.10458 | 5.84777 | 5.98674 | 5.91726 | -3.1% | Yes |
| Power-play percentage | 0.21276 | 0.20837 | 0.21364 | 0.21101 | -0.8% | Yes |
| Home win percentage, excluding 2020–21 | 0.53664 | 0.5484 | 0.5558 | 0.55210 | +2.9% | Yes |
| Home shot share | 0.51092 | 0.5110 | 0.5076 | 0.50930 | -0.3% | Yes |
| Home goal share | 0.51840 | 0.5259 | 0.5230 | 0.52445 | +1.2% | Yes |
| Highest-OVR forward point rank (expected top 3) | top 3 | 18 | 3 | 10.5 | — | No |

The shot-volume, finishing, physical, discipline, home-ice, special-teams, and fight checks pass. Forward assist production and league point concentration do not. The 100+ point count and 50-goal count also miss, and the highest-OVR forward is not reliably top three. This calibration is not complete.

## Changed gameplay values

| Parameter | Old | Final |
|---|---:|---:|
| `shooter_high_end_scale` | 0.00 | 0.44 |
| `goal_shooter_high_end_coefficient` | 0.12 | 0.02 |
| `goal_shooter_coefficient` | 0.16 | 0.08 |
| `attempt_volume_multiplier` | 1.05 | 1.10 |
| `goal_logit_bias` | -0.130 | -0.080 |
| `assist_playmaking_weight` | 1.10 | 1.50 |
| `penalty_discipline_coefficient` | -0.15 | -0.35 |
| `penalty_physical_coefficient` | 0.10 | 0.35 |
| `home_ice_shot_volume_bias` | not set | 0.025 |
| `home_ice_goal_logit_bias` | not set | 0.04 |
| `hit_physical_coefficient` | not set | 0.65 |

The home-ice and hit coefficients are new settings. Fights use the existing `default_fights_per_game = 0.231` value, now sampled in the game engine and counted in summaries.

## Reality target regeneration

From `tooling/fits`, regenerate fitted targets and `docs/reports/d2c-base-rates.md` with:

```powershell
.\.venv\Scripts\python.exe -m fits.base_rates
```

Fits tests: `pytest` — 55 passed.
