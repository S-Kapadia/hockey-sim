# D2d archetype clustering report

Generated 2026-12-16T04:09:07.041854+00:00. Fit on seasons: 2019-20, 2020-21, 2021-22, 2022-23, 2023-24, 2024-25, 2025-26.
Applied (transform only) to 2026-27 for current-roster assignments,
falling back to 2025-26 (full-sample thresholds) for anyone with too few
2026-27 games so far -- the counts below are the merged total.

GaussianMixture(covariance_type='diag'), standardized per-60 features, cluster count = authored archetype count per group (02); cluster-to-archetype labels assigned by greedy cosine-similarity match against hand-built expected-sign vectors (judgment calls, see archetypes.py docstring) -- not a statistical proof.

**Read this as a discovery/sanity-check tool, not ground truth** -- cluster-to-archetype labels
are a judgment call (greedy cosine match against a hand-built sign vector translated from 02a),
not a statistical proof. Low match scores or two clusters claiming the same label are flagged
below for review, per the task.

## Forwards (C+W shared pool, 11 clusters)

Fit on 2923 player-seasons (>= 30 GP, >= 300 min). 517 current-season players classified.

**Enforcer gate (D2d review fix):** the cluster the greedy match calls 'Enforcer' also matches
ordinary low-skill physical grinders -- real per-player fighting-major rates (events/
player_game_stats, completed seasons) now gate the label. A player only keeps 'Enforcer' (dominant or secondary) if his own fights/game is >= 0.1 (>= 20 GP required to trust the rate at all); everyone else the cluster
would have called Enforcer is relabeled Grinder instead. The cluster table's 'Real-fighter gate'
column shows what share of each Enforcer-matched cluster's own members actually clear this bar.

| Cluster | Label (best guess) | Match score | n player-seasons | Share of group | Real-fighter gate |
|---|---|---|---|---|---|
| 0 | Dynamic Playmaker | 0.668 | 438 | 0.150 | - |
| 8 | Cerebral Playmaker | 0.520 | 432 | 0.148 | - |
| 1 | Matchup Forward | 0.485 | 359 | 0.123 | - |
| 3 | Elite Two-Way | 0.756 | 295 | 0.101 | - |
| 5 | Speed Checker | -0.054 | 269 | 0.092 | - |
| 2 | Power Forward | 0.782 | 239 | 0.082 | - |
| 4 | Enforcer | 0.636 | 232 | 0.079 | 0.4% pass |
| 9 | Net-Front Grinder | 0.295 | 218 | 0.075 | - |
| 6 | Grinder | 0.818 | 183 | 0.063 | - |
| 10 | Sniper | 0.354 | 139 | 0.048 | - |
| 7 | Agitator | 0.649 | 119 | 0.041 | - |

- **Flag -- weak/negative match (score < 0.3):** cluster 5 best-guessed as 'Speed Checker' at score -0.054 -- the empirical shape doesn't clearly resemble this archetype's hand-built sign vector; treat the label as a placeholder.
- **Flag -- weak/negative match (score < 0.3):** cluster 9 best-guessed as 'Net-Front Grinder' at score 0.295 -- the empirical shape doesn't clearly resemble this archetype's hand-built sign vector; treat the label as a placeholder.

### Real dominant-archetype share by position vs. 02's starting percentages

| Position | Archetype | Real share (clustering) | Authored share (02) |
|---|---|---|---|
| C | Agitator | 0.032 | 5% |
| C | Cerebral Playmaker | 0.159 | 16.5% |
| C | Dynamic Playmaker | 0.151 | 8% |
| C | Elite Two-Way | 0.086 | 10% |
| C | Enforcer | 0.001 | 0.5% |
| C | Grinder | 0.161 | 15% |
| C | Matchup Forward | 0.148 | 18% |
| C | Net-Front Grinder | 0.109 | 3% |
| C | Power Forward | 0.046 | 10% |
| C | Sniper | 0.007 | 4% |
| C | Speed Checker | 0.100 | 10% |
| W | Agitator | 0.049 | 5% |
| W | Cerebral Playmaker | 0.136 | 10% |
| W | Dynamic Playmaker | 0.149 | 8% |
| W | Elite Two-Way | 0.116 | 8% |
| W | Enforcer | - | 0.5% |
| W | Grinder | 0.123 | 12.5% |
| W | Matchup Forward | 0.097 | 9% |
| W | Net-Front Grinder | 0.040 | 11% |
| W | Power Forward | 0.117 | 14% |
| W | Sniper | 0.088 | 11% |
| W | Speed Checker | 0.084 | 11% |

- **Flag -- share mismatch:** C/Dynamic Playmaker: clustering finds 15.1% vs 02's authored 8% (over-represented by 7.1pp).
- **Flag -- share mismatch:** C/Power Forward: clustering finds 4.6% vs 02's authored 10% (under-represented by 5.4pp).
- **Flag -- share mismatch:** C/Net-Front Grinder: clustering finds 10.9% vs 02's authored 3% (over-represented by 7.9pp).
- **Flag -- share mismatch:** W/Dynamic Playmaker: clustering finds 14.9% vs 02's authored 8% (over-represented by 6.9pp).
- **Flag -- share mismatch:** W/Net-Front Grinder: clustering finds 4.0% vs 02's authored 11% (under-represented by 7.0pp).

## Defense (6 clusters)

Fit on 1536 player-seasons (>= 30 GP, >= 300 min). 271 current-season players classified.

| Cluster | Label (best guess) | Match score | n player-seasons | Share of group | Real-fighter gate |
|---|---|---|---|---|---|
| 4 | Shutdown D | 0.504 | 386 | 0.251 | - |
| 2 | Physical Stay-at-Home | 0.755 | 331 | 0.215 | - |
| 5 | Puck-Mover | 0.640 | 295 | 0.192 | - |
| 1 | Offensive Rover | 0.769 | 192 | 0.125 | - |
| 3 | Point Shooter | 0.868 | 183 | 0.119 | - |
| 0 | Two-Way D | -0.308 | 149 | 0.097 | - |

- **Flag -- weak/negative match (score < 0.3):** cluster 0 best-guessed as 'Two-Way D' at score -0.308 -- the empirical shape doesn't clearly resemble this archetype's hand-built sign vector; treat the label as a placeholder.

### Real dominant-archetype share vs. 02's starting percentages

| Position | Archetype | Real share (clustering) | Authored share (02) |
|---|---|---|---|
| D | Offensive Rover | 0.125 | 8% |
| D | Physical Stay-at-Home | 0.215 | 20% |
| D | Point Shooter | 0.119 | 10% |
| D | Puck-Mover | 0.192 | 20% |
| D | Shutdown D | 0.251 | 22% |
| D | Two-Way D | 0.097 | 20% |

- **Flag -- share mismatch:** D/Two-Way D: clustering finds 9.7% vs 02's authored 20% (under-represented by 10.3pp).

## Goalies (3 clusters: Positional / Athletic / Hybrid)

Fit on 467 goalie-seasons (>= 15 GP, >= 600 min). 81 current-season goalies classified.

_Goalie sample is much smaller than skaters -- treat this one as more exploratory than the
forward/D clustering above._

| Cluster | Label (best guess) | Match score | n player-seasons | Share of group | Real-fighter gate |
|---|---|---|---|---|---|
| 2 | Athletic | 0.836 | 200 | 0.428 | - |
| 1 | Hybrid | 1.000 | 161 | 0.345 | - |
| 0 | Positional | 0.769 | 106 | 0.227 | - |

### Real dominant-archetype share vs. 02's starting percentages

| Position | Archetype | Real share (clustering) | Authored share (02) |
|---|---|---|---|
| G | Athletic | 0.428 | 20% |
| G | Hybrid | 0.345 | 45% |
| G | Positional | 0.227 | 35% |

- **Flag -- share mismatch:** G/Positional: clustering finds 22.7% vs 02's authored 35% (under-represented by 12.3pp).
- **Flag -- share mismatch:** G/Athletic: clustering finds 42.8% vs 02's authored 20% (over-represented by 22.8pp).
- **Flag -- share mismatch:** G/Hybrid: clustering finds 34.5% vs 02's authored 45% (under-represented by 10.5pp).

## Limitations / documented simplifications

- **No direct measurement of most rating dimensions** (agility, vision, poise, hockey sense).
  Every feature here is a real per-60 rate or percentage standing in for a 02a shape dimension --
  the sign vectors in `archetypes.py` are my translation, not a fitted relationship.
- **Quality still leaks into shape.** A great player tends to score positively on several features
  at once (e.g. Two-Way D and Offensive Rover both want +corsi/+points), which can pull two
  different authored archetypes toward the same empirical cluster region. Flagged per-group above
  when it produces a duplicate/unclaimed label, but a clean match score doesn't rule it out either.
- **Centers vs wingers are clustered together** (per 02, same archetype pool) -- the position split
  only shows up in the *share by position* breakdown, not in the clustering itself.
- **Goalie features are ratios chosen to resist pure quality** (e.g. hd_minus_ld is a difference,
  not a level) but a goalie having simply a great season everywhere still isn't fully separable
  from a goalie whose shape is truly balanced (Hybrid) -- see the neutral-label note in
  `assign_clusters`.
- **Current-season (2026-27) assignments use partial-season data** (lower GP/icetime floor) and
  are a transform through the already-fit model, not a refit -- naturally noisier than the
  completed-season clustering itself.
