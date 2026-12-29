# D3 on-ice attempt-volume structural check

Full regular seasons, seeds 42 and 123456. The CLI now records 5v5 on-net shots
and seconds by the deployed forward-line rank and D-pair rank. Rates below are
combined across both teams and weighted by recorded unit TOI.

## Reality target

Computed from `moneypuck_gamelevel_lines`, seasons 2019-20 through 2025-26,
situation `5on5`. MoneyPuck's `iceTimeRank` is ranked separately for each game,
team, and unit position. Shot rates use `shotsOnGoalFor`/`shotsOnGoalAgainst`
divided by `icetime` seconds and multiplied by 3600.

| Unit rank | Reality SF/60 | Reality SA/60 | Rows |
|---|---:|---:|---:|
| F1 | 31.249 | 28.029 | 17,017 |
| F2 | 30.031 | 28.410 | 17,016 |
| F3 | 28.705 | 28.217 | 17,016 |
| F4 | 26.977 | 28.319 | 17,016 |
| D1 | 28.582 | 28.017 | 17,016 |
| D2 | 28.477 | 28.654 | 17,016 |
| D3 | 27.681 | 28.756 | 17,018 |

Run the target query from `tooling/fits`:

```powershell
@'
import duckdb
c = duckdb.connect('../../data/reality.duckdb', read_only=True)
q = '''
SELECT position, CAST(iceTimeRank AS INTEGER) AS rank, COUNT(*) AS rows,
       SUM(icetime)/3600 AS toi_hours,
       SUM(shotsOnGoalFor) AS sf, SUM(shotsOnGoalAgainst) AS sa,
       3600.0*SUM(shotsOnGoalFor)/SUM(icetime) AS sf_per60,
       3600.0*SUM(shotsOnGoalAgainst)/SUM(icetime) AS sa_per60
FROM moneypuck_gamelevel_lines
WHERE season BETWEEN '2019-20' AND '2025-26'
  AND situation='5on5' AND position IN ('line','pairing') AND iceTimeRank BETWEEN 1 AND 4
GROUP BY position, rank ORDER BY position, rank
'''
print('position,rank,rows,TOI_hours,shots_for,shots_against,SF/60,SA/60')
for row in c.execute(q).fetchall():
    print(','.join(str(round(x, 3)) if isinstance(x, float) else str(x) for x in row))
'@ | .\.venv\Scripts\python.exe -
```

## Sim line rates

| Unit rank | Seed 42 SF/60 | Seed 42 SA/60 | Seed 123456 SF/60 | Seed 123456 SA/60 | Two-seed SF/60 | Two-seed SA/60 | Reality SF/60 | Reality SA/60 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| F1 | 37.23 | 30.89 | 36.77 | 30.59 | 37.00 | 30.74 | 31.249 | 28.029 |
| F2 | 33.00 | 33.26 | 32.69 | 32.98 | 32.85 | 33.12 | 30.031 | 28.410 |
| F3 | 30.44 | 32.97 | 30.02 | 32.91 | 30.23 | 32.94 | 28.705 | 28.217 |
| F4 | 29.55 | 35.58 | 29.12 | 34.47 | 29.34 | 35.03 | 26.977 | 28.319 |
| D1 | 34.60 | 32.33 | 34.12 | 31.81 | 34.36 | 32.07 | 28.582 | 28.017 |
| D2 | 32.45 | 32.76 | 32.08 | 32.28 | 32.27 | 32.52 | 28.477 | 28.654 |
| D3 | 31.50 | 33.95 | 31.17 | 33.79 | 31.34 | 33.87 | 27.681 | 28.756 |

Unit-level use is now present and does spread line rates, but the output remains
high, especially shots against and the upper forward and defense pairs. Global
shot volume, line TOI composition, defensive weighting, and the fitted target
definition need D3 calibration before this passes.

## Requested full-season gates

Two-seed means from the same code and parameter values:

| Metric | Reality target | Seed 42 | Seed 123456 | Mean | Mean delta |
|---|---:|---:|---:|---:|---:|
| Points rank 1 | 142.14 | 129 | 145 | 137.00 | -3.6% |
| Points rank 5 | 114.48 | 121 | 122 | 121.50 | +6.1% |
| Points rank 10 | 103.32 | 118 | 111 | 114.50 | +10.8% |
| Points rank 25 | 88.33 | 91 | 95 | 93.00 | +5.3% |
| Points rank 50 | 76.43 | 77 | 82 | 79.50 | +4.0% |
| Players at 100+ points | 12.29 | 19 | 17 | 18.00 | +46.5% |
| Forward goals rank 1 | 64.28 | 69.00 | 70.00 | 69.50 | +8.1% |
| Forward goals rank 5 | 49.48 | 57.47 | 63.27 | 60.37 | +22.0% |
| Forward goals rank 10 | 44.60 | 53.05 | 55.00 | 54.03 | +21.1% |
| Forward goals rank 25 | 37.94 | 40.00 | 43.08 | 41.54 | +9.5% |
| Forward goals rank 50 | 32.21 | 33.21 | 35.00 | 34.11 | +5.9% |
| Forward assists rank 1 | 95.46 | 90.00 | 104.00 | 97.00 | +1.6% |
| Forward assists rank 5 | 74.37 | 69.10 | 74.00 | 71.55 | -3.8% |
| Forward assists rank 10 | 65.25 | 65.78 | 69.82 | 67.80 | +3.9% |
| Forward assists rank 25 | 52.93 | 56.37 | 58.48 | 57.43 | +8.5% |
| Forward assists rank 50 | 43.88 | 46.31 | 45.65 | 45.98 | +4.8% |
| Forward shots rank 1 | 386.97 | 492.00 | 465.00 | 478.50 | +23.7% |
| Forward shots rank 10 | 302.76 | 367.36 | 370.65 | 369.01 | +21.9% |
| Forward shots rank 50 | 231.99 | 255.00 | 253.31 | 254.16 | +9.6% |
| 50-goal forwards | 3.20 | 15 | 14 | 14.50 | +353.1% |
| Forward assists per goal | 1.3553 | 1.3452 | 1.3527 | 1.3490 | -0.5% |
| Defense assists per goal | 3.6060 | 3.5610 | 3.4926 | 3.5268 | -2.2% |
| Goals/game, both teams | 6.1046 | 6.3081 | 6.4554 | 6.3818 | +4.5% |
| Power-play percentage | 0.2128 | 0.2369 | 0.2428 | 0.2398 | +2.7 pp |
| Highest-OVR forward point rank | Top 3 | 4 | 3 | 3.5 | Miss |
| Home win percentage | 0.5366 | 0.5491 | 0.5424 | 0.5458 | +1.7% |
| Hits rank 1 | 408.50 | 409.23 | 365.22 | 387.23 | -5.2% |
| Hits rank 10 | 290.77 | 281.58 | 300.63 | 291.11 | +0.1% |
| Hits rank 50 | 207.55 | 210.00 | 204.00 | 207.00 | -0.3% |
| PIM rank 1 | 184.57 | 252.00 | 190.40 | 221.20 | +19.8% |
| PIM rank 10 | 125.20 | 123.86 | 117.00 | 120.43 | -3.8% |
| PIM rank 50 | 77.44 | 80.00 | 81.00 | 80.50 | +4.0% |

## Gameplay value changes in the working tree

| Parameter | HEAD value | Working value |
|---|---:|---:|
| `attempt_volume_multiplier` | 1.05 | 1.10 |
| `goal_logit_bias` | -0.130 | -0.080 |
| `shooter_high_end_scale` | 0.00 | 0.44 |
| `assist_playmaking_weight` | 1.10 | 1.50 |
| `home_ice_shot_volume_bias` | unset | 0.025 |
| `home_ice_goal_logit_bias` | unset | 0.04 |
| `hit_physical_coefficient` | unset | 0.65 |
| `goal_shooter_coefficient` | 0.16 | 0.08 |
| `goal_shooter_high_end_coefficient` | 0.12 | 0.02 |
| `penalty_discipline_coefficient` | -0.15 | -0.35 |
| `penalty_physical_coefficient` | 0.10 | 0.35 |

The attempt formula itself retains `alpha = 0.14`. Unit attack is the mean of
each deployed skater's shot generation, transition, and playmaking composites;
unit defence is the mean of shot suppression and shot blocking. League reference
means are frozen once from the generated roster. Each 10-point offence advantage
or 10-point defence disadvantage multiplies expected attempts by `exp(0.14)`.
