# D2d archetype clustering v2 report (composition/ratio features)

Generated 2026-12-16T04:09:10.495361+00:00. Fit on seasons: 2019-20, 2020-21, 2021-22, 2022-23, 2023-24, 2024-25, 2025-26.

v2: composition/ratio features (quality divided out), percentile-rank then z-scored; GaussianMixture(covariance_type='diag'); cluster count k chosen by BIC per group (swept, not fixed); cluster-to-archetype labels via the same greedy cosine-match-against-hand-built-sign-vector approach as v1, re-translated onto the new feature space. Goalies not re-clustered (style not observable in these stats per the review).

Sample floors: >= 30 GP, >= 300 min, >= 5 points (ratio features need a non-trivial points denominator to mean anything).
Point-shot threshold (D): shots >= 50 ft (~75th percentile+ of all shot distances).
Enforcer fighting-rate gate (unchanged from v1): >= 0.1 fights/game, >= 20 GP to trust the rate.

**Read this as a second opinion, not a replacement for v1** -- v1 (per-60 levels) and v2
(composition ratios) ask different questions of the data. Where they agree a mismatch is real
and the match score is decent, that's a much stronger signal than either alone.

## Forwards

BIC swept over k in [4, 16]; chosen k = **13** (authored archetype count: 11).

| k | BIC |
|---|---|
| 4 | 60171.7 |
| 5 | 59906.7 |
| 6 | 59832.3 |
| 7 | 59414.9 |
| 8 | 59319.6 |
| 9 | 59455.9 |
| 10 | 59171.8 |
| 11 | 59057.3 |
| 12 | 59160.0 |
| 13 | 58863.1 **<- chosen** |
| 14 | 59101.4 |
| 15 | 58927.4 |
| 16 | 59150.8 |

### Clusters

| Cluster | Label (best guess) | Match score | Overflow? | n | Share | Enforcer gate |
|---|---|---|---|---|---|---|
| 2 | Dynamic Playmaker | 0.748 | yes | 423 | 0.147 | - |
| 12 | Power Forward | 0.244 | no | 340 | 0.118 | - |
| 6 | Elite Two-Way | 0.901 | no | 314 | 0.109 | - |
| 10 | Cerebral Playmaker | 0.434 | yes | 307 | 0.107 | - |
| 7 | Enforcer | 0.557 | no | 240 | 0.083 | 0.4% pass |
| 5 | Cerebral Playmaker | 0.804 | no | 226 | 0.079 | - |
| 8 | Speed Checker | 0.670 | no | 210 | 0.073 | - |
| 1 | Net-Front Grinder | 0.692 | no | 186 | 0.065 | - |
| 9 | Sniper | 0.770 | no | 161 | 0.056 | - |
| 11 | Dynamic Playmaker | 0.882 | no | 160 | 0.056 | - |
| 4 | Grinder | 0.826 | no | 128 | 0.044 | - |
| 0 | Matchup Forward | 0.828 | no | 115 | 0.040 | - |
| 3 | Agitator | 0.086 | no | 68 | 0.024 | - |

- **Flag -- duplicate label assignment:** ['Cerebral Playmaker', 'Dynamic Playmaker']

- **Flag -- weak/negative match (score < 0.3):** cluster 3 best-guessed as 'Agitator' at score 0.086 -- the empirical shape doesn't clearly resemble this archetype's hand-built sign vector; treat the label as a placeholder.
- **Flag -- weak/negative match (score < 0.3):** cluster 12 best-guessed as 'Power Forward' at score 0.244 -- the empirical shape doesn't clearly resemble this archetype's hand-built sign vector; treat the label as a placeholder.

### Real dominant-archetype share by position vs. 02's (updated) starting percentages

| Position | Archetype | Real share (clustering) | Authored share (02) |
|---|---|---|---|
| C | Agitator | 0.039 | 5% |
| C | Cerebral Playmaker | 0.239 | 16.5% |
| C | Dynamic Playmaker | 0.168 | 8% |
| C | Elite Two-Way | 0.146 | 10% |
| C | Enforcer | - | 0.5% |
| C | Grinder | 0.142 | 15% |
| C | Matchup Forward | 0.056 | 18% |
| C | Net-Front Grinder | 0.049 | 3% |
| C | Power Forward | 0.087 | 10% |
| C | Sniper | 0.016 | 4% |
| C | Speed Checker | 0.057 | 10% |
| W | Agitator | 0.008 | 5% |
| W | Cerebral Playmaker | 0.131 | 10% |
| W | Dynamic Playmaker | 0.237 | 8% |
| W | Elite Two-Way | 0.072 | 8% |
| W | Enforcer | 0.001 | 0.5% |
| W | Grinder | 0.113 | 12.5% |
| W | Matchup Forward | 0.024 | 9% |
| W | Net-Front Grinder | 0.080 | 11% |
| W | Power Forward | 0.149 | 14% |
| W | Sniper | 0.096 | 11% |
| W | Speed Checker | 0.089 | 11% |

- **Flag -- share mismatch:** C/Dynamic Playmaker: clustering finds 16.8% vs 02's authored 8% (over-represented by 8.8pp).
- **Flag -- share mismatch:** C/Cerebral Playmaker: clustering finds 23.9% vs 02's authored 16.5% (over-represented by 7.4pp).
- **Flag -- share mismatch:** C/Matchup Forward: clustering finds 5.6% vs 02's authored 18% (under-represented by 12.4pp).
- **Flag -- share mismatch:** W/Dynamic Playmaker: clustering finds 23.7% vs 02's authored 8% (over-represented by 15.7pp).
- **Flag -- share mismatch:** W/Matchup Forward: clustering finds 2.4% vs 02's authored 9% (under-represented by 6.6pp).

## Defense

BIC swept over k in [3, 12]; chosen k = **8** (authored archetype count: 6).

| k | BIC |
|---|---|
| 3 | 25779.0 |
| 4 | 25538.7 |
| 5 | 25509.5 |
| 6 | 25138.1 |
| 7 | 25549.5 |
| 8 | 25119.0 **<- chosen** |
| 9 | 25536.4 |
| 10 | 25650.4 |
| 11 | 25265.6 |
| 12 | 25280.8 |

### Clusters

| Cluster | Label (best guess) | Match score | Overflow? | n | Share | Enforcer gate |
|---|---|---|---|---|---|---|
| 1 | Shutdown D | 0.233 | yes | 371 | 0.253 | - |
| 5 | Shutdown D | 0.752 | no | 344 | 0.234 | - |
| 7 | Offensive Rover | 0.794 | yes | 206 | 0.140 | - |
| 3 | Point Shooter | 0.293 | no | 165 | 0.112 | - |
| 0 | Offensive Rover | 0.853 | no | 119 | 0.081 | - |
| 4 | Puck-Mover | 0.622 | no | 108 | 0.074 | - |
| 6 | Physical Stay-at-Home | 0.550 | no | 98 | 0.067 | - |
| 2 | Two-Way D | 0.420 | no | 57 | 0.039 | - |

- **Flag -- duplicate label assignment:** ['Offensive Rover', 'Shutdown D']

- **Flag -- weak/negative match (score < 0.3):** cluster 1 best-guessed as 'Shutdown D' at score 0.233 -- the empirical shape doesn't clearly resemble this archetype's hand-built sign vector; treat the label as a placeholder.
- **Flag -- weak/negative match (score < 0.3):** cluster 3 best-guessed as 'Point Shooter' at score 0.293 -- the empirical shape doesn't clearly resemble this archetype's hand-built sign vector; treat the label as a placeholder.

### Real dominant-archetype share vs. 02's starting percentages

| Position | Archetype | Real share (clustering) | Authored share (02) |
|---|---|---|---|
| D | Offensive Rover | 0.221 | 8% |
| D | Physical Stay-at-Home | 0.067 | 20% |
| D | Point Shooter | 0.112 | 10% |
| D | Puck-Mover | 0.074 | 20% |
| D | Shutdown D | 0.487 | 22% |
| D | Two-Way D | 0.039 | 20% |

- **Flag -- share mismatch:** D/Offensive Rover: clustering finds 22.1% vs 02's authored 8% (over-represented by 14.1pp).
- **Flag -- share mismatch:** D/Puck-Mover: clustering finds 7.4% vs 02's authored 20% (under-represented by 12.6pp).
- **Flag -- share mismatch:** D/Two-Way D: clustering finds 3.9% vs 02's authored 20% (under-represented by 16.1pp).
- **Flag -- share mismatch:** D/Shutdown D: clustering finds 48.7% vs 02's authored 22% (over-represented by 26.7pp).
- **Flag -- share mismatch:** D/Physical Stay-at-Home: clustering finds 6.7% vs 02's authored 20% (under-represented by 13.3pp).

## Goalies

Not re-clustered in v2 -- style (Positional/Athletic/Hybrid) isn't observable in these stats
per the review; authored shares (35/20/45) stand unchanged regardless of v1's clustering result.

## Recommendation table

A change is recommended only where the mismatch still clears 5.0pp **and** the
best-matching cluster's match score is >= 0.5, **and** the archetype isn't one the review marked
"style, not observable in stats" (Speed Checker, Net-Front Grinder, Elite Two-Way, Two-Way D --
those keep their authored share regardless of what the clustering finds). Goalies are excluded
entirely for the same reason.

### Forwards

| Position | Archetype | Authored % | Real % | Match score | Mismatch? | Excluded (style)? | Recommend change? | Suggested % |
|---|---|---|---|---|---|---|---|---|
| C | Matchup Forward | 18 | 5.6 | 0.828 | yes | no | **YES** | 5.6 |
| C | Dynamic Playmaker | 8 | 16.8 | 0.882 | yes | no | **YES** | 16.8 |
| C | Cerebral Playmaker | 16.5 | 23.9 | 0.804 | yes | no | **YES** | 23.9 |
| C | Elite Two-Way | 10 | 14.6 | 0.901 | no | yes | no | 10 |
| C | Speed Checker | 10 | 5.7 | 0.670 | no | yes | no | 10 |
| C | Sniper | 4 | 1.6 | 0.770 | no | no | no | 4 |
| C | Net-Front Grinder | 3 | 4.9 | 0.692 | no | yes | no | 3 |
| C | Power Forward | 10 | 8.7 | 0.244 | no | no | no | 10 |
| C | Agitator | 5 | 3.9 | 0.086 | no | no | no | 5 |
| C | Grinder | 15 | 14.2 | 0.826 | no | no | no | 15 |
| C | Enforcer | 0.5 | 0.0 | 0.557 | no | no | no | 0.5 |
| W | Dynamic Playmaker | 8 | 23.7 | 0.882 | yes | no | **YES** | 23.7 |
| W | Matchup Forward | 9 | 2.4 | 0.828 | yes | no | **YES** | 2.4 |
| W | Agitator | 5 | 0.8 | 0.086 | no | no | no | 5 |
| W | Cerebral Playmaker | 10 | 13.1 | 0.804 | no | no | no | 10 |
| W | Net-Front Grinder | 11 | 8.0 | 0.692 | no | yes | no | 11 |
| W | Speed Checker | 11 | 8.9 | 0.670 | no | yes | no | 11 |
| W | Sniper | 11 | 9.6 | 0.770 | no | no | no | 11 |
| W | Grinder | 12.5 | 11.3 | 0.826 | no | no | no | 12.5 |
| W | Power Forward | 14 | 14.9 | 0.244 | no | no | no | 14 |
| W | Elite Two-Way | 8 | 7.2 | 0.901 | no | yes | no | 8 |
| W | Enforcer | 0.5 | 0.1 | 0.557 | no | no | no | 0.5 |

### Defense

| Position | Archetype | Authored % | Real % | Match score | Mismatch? | Excluded (style)? | Recommend change? | Suggested % |
|---|---|---|---|---|---|---|---|---|
| D | Shutdown D | 22 | 48.7 | 0.752 | yes | no | **YES** | 48.7 |
| D | Two-Way D | 20 | 3.9 | 0.420 | yes | yes | no | 20 |
| D | Offensive Rover | 8 | 22.1 | 0.853 | yes | no | **YES** | 22.1 |
| D | Physical Stay-at-Home | 20 | 6.7 | 0.550 | yes | no | **YES** | 6.7 |
| D | Puck-Mover | 20 | 7.4 | 0.622 | yes | no | **YES** | 7.4 |
| D | Point Shooter | 10 | 11.2 | 0.293 | no | no | no | 10 |

**9 archetype/position pairs recommended for a share change.** No doc edits made -- this is a report only, per the task.

## Limitations

- **Sign vectors for v2's ratio feature space are a fresh, more speculative translation of 02a**
  than v1's per-60-level vectors were -- ratios like "A1 share" or "shots per point" map onto
  02a's qualitative table less directly than plain rate levels. Treat low match scores here as
  more expected, not as evidence the method is broken.
- **Agitator has no dedicated feature in this set** -- v1 had PIM/60 as a direct signal; v2's
  composition features don't include penalty minutes at all, so Agitator is distinguished only
  by elevated hits with otherwise unremarkable ratios. Its very low match score below reflects
  that gap, not necessarily a bad cluster.
- **Shutdown D and Physical Stay-at-Home share almost the same sign vector** in this feature set
  (both: low offense, high hits/blocks/PK, D-zone-heavy) -- there's no feature here that cleanly
  separates "positional defender" from "physical stay-at-home" the way real scouting would.
- **`shots_per_point` and `goals_share`/`a1_share` require points >= 5** -- excludes some genuine bottom-pairing D and 4th-line forwards from this
  specific clustering (not from the roster/prospect pipeline, which is untouched).
- **BIC picking k != 11 (forwards) / 6 (D) is expected, not a bug** -- it means the data's
  natural grouping in this feature space doesn't line up one-to-one with the authored archetype
  count. Overflow clusters (see the `overflow` column) share a label with another cluster by
  design, not by mistake.
