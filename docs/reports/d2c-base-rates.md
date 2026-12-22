# D2c base rates report

Generated 2026-12-22T17:20:15.214527+00:00. Seasons: 2019-20, 2020-21, 2021-22, 2022-23, 2023-24, 2024-25, 2025-26 (regular season only).
Every value is **central (pooled across seasons)** with a **range** = min-max of the
per-season value, per 11's calibration philosophy. `n/a` means too little data in-sample
to trust a value (see min-sample thresholds in `base_rates.py`).

## Shot attempts per 60, by game state (score states pooled for readability; full detail in JSON)

| State | Attempts/60 | NHL reference |
|---|---|---|
| 5v5 (tied) | 58.08 (range 54.6-60.7) | this is Corsi (unblocked+blocked attempts); public 5v5 Corsi-for/60 sits ~55-62 |
| 3v3/leading | n/a | - |
| 3v3/tied | 54.94 (range 50.9-57.8) | - |
| 3v3/trailing | n/a | - |
| 4v4/leading | 36.04 (range 33.6-38) | - |
| 4v4/tied | 43.07 (range 41.7-47.8) | - |
| 4v4/trailing | 40.11 (range 35.6-46.5) | - |
| 4v5/leading | 13.36 (range 11.8-15.5) | - |
| 4v5/tied | 14.37 (range 12.6-18.7) | - |
| 4v5/trailing | 15.61 (range 13.4-22.5) | - |
| 5v3/leading | 132.2 (range 77-160) | - |
| 5v3/tied | 142 (range 97.3-161) | - |
| 5v3/trailing | 147.3 (range 110-185) | - |
| 5v4/leading | 87.92 (range 80.5-94.4) | - |
| 5v4/tied | 91.15 (range 84.7-99) | - |
| 5v4/trailing | 91.39 (range 85.2-98.5) | - |
| 5v5/leading | 52.7 (range 49.9-54.9) | - |
| 5v5/trailing | 61.69 (range 56.9-65.1) | - |
| empty_net/leading | 52.47 (range 46.3-63.8) | - |
| empty_net/tied | 5.902 | - |
| empty_net/trailing | 5.061 | - |
| other/leading | 72.92 (range 64.3-93.4) | - |
| other/tied | 86.16 (range 78.5-95.1) | - |
| other/trailing | 154.9 (range 140-168) | - |

## Block / missed share of attempts, by state

| State | Blocked share | Missed share |
|---|---|---|
| 3v3 | 0.1547 (range 0.14-0.176) | 0.2054 (range 0.188-0.226) |
| 4v4 | 0.2205 (range 0.205-0.235) | 0.21 (range 0.182-0.234) |
| 4v5 | 0.1246 (range 0.109-0.157) | 0.1662 (range 0.152-0.185) |
| 5v3 | 0.2005 (range 0.16-0.227) | 0.2357 (range 0.207-0.273) |
| 5v4 | 0.2443 (range 0.229-0.269) | 0.2227 (range 0.205-0.255) |
| 5v5 | 0.2661 (range 0.244-0.29) | 0.2231 (range 0.204-0.256) |
| empty_net | 0.2194 (range 0.181-0.263) | 0.3258 (range 0.277-0.36) |
| other | 0.3006 (range 0.27-0.331) | 0.2194 (range 0.193-0.254) |

_Reference: 5v5 blocked share roughly 12-15% of 5v5 attempts, missed share roughly 22-25% of 5v5 attempts._

## D share of shot attempts

- D: 0.337 (range 0.327-0.352)
  (reference: D typically ~35-38% of team shot attempts)

## Danger tiers (5, binned on MoneyPuck xG quintiles)

Tier edges (xG): very_low < 0.0127 <= low < 0.0253 <= medium < 0.0511 <= high < 0.1023 <= very_high

**Definition:** rebound rate after a save = count of saves (on-net, non-goal unblocked shots)
where MoneyPuck's own `shotGeneratedRebound` flag is set on that same shot, divided by the count
of saves -- numerator and denominator are the same `shotWasOnGoal=1 AND goal=0` population, so
the two can't drift out of definitional sync with each other.

- 0.08351 (range 0.0662-0.102)  (no independent cross-check source for this one -- `shotGeneratedRebound` is MoneyPuck's own
 model output, not something we can verify against a second data source the way the EN-goal
 count below is; take it as MoneyPuck's definition of a rebound, not a universal one)

Full share-per-tier and goal-rate-per-tier/type/state cross-tabs are in the JSON
(`danger_tiers.share_per_tier`, `danger_tiers.goal_rate_per_tier`) -- too large for this table.

## Assists

- Assisted-goal share: 0.9352 (range 0.931-0.938)
- D share of primary assists: 0.266 (range 0.262-0.269)
- D share of secondary assists: 0.3714 (range 0.361-0.385)
- Primary share of all assists: 0.5532 (range 0.552-0.555) (reference: ~55-58%, since every goal has at most one A1 but can have 0 or 1 A2)
- **Data-based cross-check** -- total assists handed out per goal: 1.691 (range 1.68-1.7) (expected ~1.6-1.7; this is total A1+A2 counts over goal count, independent of the assisted-goal-share figure above)

## Shift lengths (real shifts, type_code=517 only -- excludes the known 505 marker rows)

| Group | Mean (s) | p25/p50/p75 (s) |
|---|---|---|
| F | 46.87 (range 46.2-47.6) | 33/45/58 |
| D | 48.75 (range 48.4-49.3) | 34/46/60 |

_Reference: F shifts ~45s, D shifts ~48-52s (D shifts run slightly longer)._

## TOI share by line/pair rank, split by state (5v5 / PP / PK)

5v5 (lines/pairs, share of each position group's 5v5 TOI -- shift matched to the state active
at the shift's start, a per-shift approximation; see Limitations):

| Group | Rank | Share |
|---|---|---|
| D | 1 | 0.1979 (range 0.197-0.199) |
| D | 2 | 0.1683 (range 0.167-0.169) |
| D | 3 | 0.1318 (range 0.131-0.132) |
| D | 4 | 0.07856 (range 0.0696-0.0832) |
| F | 1 | 0.1073 (range 0.106-0.108) |
| F | 2 | 0.09075 (range 0.0903-0.0911) |
| F | 3 | 0.07743 (range 0.0772-0.0777) |
| F | 4 | 0.05886 (range 0.058-0.06) |

Special teams (PP1/PP2, PK1/PK2 -- all skaters ranked together per unit, share of team PP/PK TOI,
exact interval overlap, not the shift-start approximation used for 5v5 above):

| Unit | Share |
|---|---|
| PK1 | 0.1308 (range 0.127-0.134) |
| PK2 | 0.07958 (range 0.0778-0.0804) |
| PP1 | 0.124 (range 0.117-0.129) |
| PP2 | 0.06343 (range 0.0606-0.0657) |

_PP1/PP2 and PK1/PK2 are ranked **within each game**, not a season-long "who's on the depth
chart's top unit" label -- verified against raw per-game overlap (e.g. one spot-checked game:
238s of real team PP time, shift overlaps summed to exactly 238*5=1190 player-seconds, confirming
the overlap math itself is exact). What drags PP1's *share* down to ~12% is that within a single
game, PP time is often split across 8-11 different players (multiple separate penalties, bench
personnel taking the first few seconds before the regular unit comes on, etc.), not a clean 5-man
top unit playing nearly the whole time -- so 'top 5 by TOI that game' isn't as dominant a slice
of the pie as a season-aggregated PP1-unit stat would suggest. Take this as what it measures
(per-game top-N-by-TOI share), not a proxy for 'how good is this team's natural PP1 unit.'_

## Faceoffs

- Faceoffs per game (total, one event per draw): 56.54 (range 55.8-57.2) (reference: ~60-64 total/game, i.e. ~30-32/team)
- Zone mix (O/D/N): see JSON `faceoffs.zone_mix` (reference: roughly even, slight O-zone tilt for home team draws)

## Penalties, fights, PP opportunities

- PP opportunities per team per game: 2.778 (range 2.57-2.93) (reference: ~3.0-3.5/team/game; modern NHL ~20-21%)
- PP conversion (PP goals / net PP opportunities): 0.2128 (range 0.198-0.222)
- Fights per game (league-wide): 0.231 (range 0.179-0.255) (reference: modern NHL well under 1 fight per 3 games)
- Penalty type mix and per-60-by-state: see JSON `penalties.penalty_type_mix`, `penalties.penalties_per_60_by_state`
  (PP opportunities above are netted of coincidental/offsetting minors -- pairs of simultaneous
  penalties on both teams cancel to 4v4 rather than counting as a PP for either side)

## Other events, per 60 (all situations)

| Event | Per 60 |
|---|---|
| takeaway | 6.232 (range 4.55-7.3) |
| giveaway | 10.62 (range 7.63-15.2) |
| blocked-shot | 14.84 (range 12.8-16.8) |
| hit | 21.73 (range 20.2-22.7) |

## Empty net / 6v5 / OT / shootout / home ice

- 6v5 (pulled-goalie team) attempts/60: 176.1 (range 162-191)
- EN goal rate per attempt at an empty net: 0.451 (range 0.377-0.522) ('empty_net' here is broader than the popular desperation-pull stat -- it's any shot while
  the opponent's goalie is out for any reason, including delayed-penalty extra-attacker pulls)
- Pull timing by deficit: see JSON `empty_net.pulls_in_3rd_by_deficit_count_per_season` (counts per season per deficit bucket, 3rd period only)

**Data-based cross-check** -- EN goals per season counted two independent ways (NHL pbp's
goalie-in flags vs. MoneyPuck's own awayEmptyNet/homeEmptyNet flags on the same underlying games):

| Season | NHL pbp | MoneyPuck | Ratio |
|---|---|---|---|
| 2019-20 | 320 | 303 | 1.0561 |
| 2020-21 | 262 | 262 | 1.0 |
| 2021-22 | 476 | 476 | 1.0 |
| 2022-23 | 438 | 437 | 1.0023 |
| 2023-24 | 447 | 447 | 1.0 |
| 2024-25 | 524 | 495 | 1.0586 |
| 2025-26 | 508 | 471 | 1.0786 |

- Home win %: 0.5366 (range 0.522-0.562) (reference: modern NHL ~53-55%; 2020-21 excluded, no fans)
- Shootout success rate per attempt: 0.3186 (range 0.295-0.337) (reference: modern NHL ~33%)
- OT/SO/REG frequency: see JSON `ot_so_home.ot_so_frequency`

## Goalie back-to-backs (within-goalie GSAx/60 comparison)

Same goalie, back-to-back start vs. rested start, GSAx/60 = (MoneyPuck xGoals - goals
allowed) per 60, all situations. Per-goalie b2b-minus-rested difference, averaged
(TOI-weighted) across goalies with >= 3 appearances of each kind
-- this is a paired/within-goalie design, not a pooled between-goalie one, so it isn't
distorted by teams preferentially starting their better goalie on the tired night.

- GSAx/60, b2b minus rested: 0.0121 (range -1.67-0.492)
- Goalies qualifying: 34
- Back-to-back appearances: 175; rested appearances: 1984

_A negative value means a goalie allows more than their expected goals (by MoneyPuck's
model) on the second night of a back-to-back relative to their own rested nights. If this
comes out near zero, that's a real finding worth keeping as-is, not a bug to chase -- modern
NHL teams manage goalie workload carefully, which would shrink exactly this effect._

## Limitations / documented simplifications

- **5v5 TOI-by-rank's state match is per-shift (by shift start), not exact sub-shift overlap.**
  Shifts carry no situation code, so a shift that starts 5v5 and ends mid-penalty is counted
  entirely as 5v5. Shifts are short (~45-50s) relative to how long 5v5 persists, so this should
  be a small effect there. PP/PK use exact interval overlap instead (see the TOI-by-rank section
  above), since special-teams states are short enough that the per-shift approximation produced
  visibly wrong numbers (too many players credited with meaningful PP/PK time).
- **Score state uses the running score *before* the event**, computed from cumulative goal
  counts (not the NHL API's own home_score/away_score fields, which are only populated on
  the goal event itself) -- confirmed by a test (`test_goal_event_uses_score_before_itself_not_after`).
- **Any skater combination outside {5v5, 5v4, 4v5, 4v4, 3v3, 5v3, empty_net} is pooled into**
  **`other`** (e.g. 4v3, 6v5 is broken out separately as its own metric, not folded into `other`).
- **MoneyPuck shot files exclude blocked shots by design** (11's known gaps) -- danger tiers,
  goal rates, and rebound rates are therefore over unblocked attempts only, consistent with 03b.

## E2 calibration targets (regular season, league game totals)

- Goals/game, both teams, regulation + OT, shootout winner excluded: 6.105
- Shots on goal/game, both teams: 60.14
- Shooting percentage: 0.1015
- Save percentage: 0.9038
- PP conversion: 0.2128 (range 0.198-0.222); PK rate: 0.7872
- PP opportunities/team/game: 2.778 (range 2.57-2.93)
- OT rate: 0.2237; shootout rate: 0.07356
- Empty-net goals/game: n/a
- 3v3 OT goals per five minutes / OT scoring rate: 1.031 / 0.6712
- OT scoring rate is OTs decided before a shootout divided by all games reaching OT: 0.6712
- 84-game point concentration and 100-point player counts by season: see JSON `calibration_targets.production_concentration` (7 seasons).
- League-wide assists per goal: 1.691 (range 1.68-1.7)
- D share of attempts / goals: 0.337 (range 0.327-0.352) / 0.1462
- D shooting percentage: 0.05255
- Top-D goals / points by season and top-1/top-5 points per 60: see JSON `calibration_targets.position_and_star_targets`.
- Top-D points central mean excludes 2020-21; listed per-season values are raw regular-season totals.
- P/60 leaders include only player-seasons with at least 800 regular-season all-situations minutes.
- Per-team-game spread (mean, SD, p05, p95): see JSON `calibration_targets.team_game_spread`.
- Mean shift seconds F/D: 46.87 (range 46.2-47.6) / 48.75 (range 48.4-49.3)
- Danger-tier shares and average F/D/top-pair D TOI seconds: see JSON `calibration_targets`.
