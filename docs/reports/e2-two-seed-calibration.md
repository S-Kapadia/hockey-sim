# E2 two-seed calibration

Both regular-season runs use the fitted Reality DB targets and the authored
save-zone mix. Seed files: `seed42.sqlite` and `seed123456.sqlite`.

## League and usage

| Metric | Seed 42 | Seed 123456 | D2c target |
| --- | ---: | ---: | ---: |
| Goals per game, both teams | 6.123 | 6.200 | 6.105 |
| Shots on goal per game, both teams | 60.563 | 60.560 | 60.138 |
| Shooting percentage | 10.110% | 10.238% | 10.151% |
| Save percentage | 89.902% | 89.775% | 90.375% |
| PP conversion | 21.618% | 20.308% | 21.276% |
| Top-pair D TOI per player | 1,442.0 s | 1,446.7 s | 1,423.1 s |
| Top-pair D mean shift | 48.85 s | 48.79 s | 48.54 s |
| Rebound events | 6,233 (4.638/game) | 6,231 (4.636/game) | — |

Top-pair D usage is within 24 seconds of target TOI and 0.32 seconds of target
shift length in both seeds.

## Defense scoring and star separation

| Metric | Seed 42 | Seed 123456 | D2c target |
| --- | ---: | ---: | ---: |
| D share of attempts | 33.43% | 33.69% | 33.70% |
| D shooting percentage | 4.80% | 4.92% | 5.25% |
| D share of goals | 13.99% | 14.24% | 14.65% |
| Top D goals | 23 | 22 | 26.14 mean |
| Top D points | 80 | 73 | 96.14 mean |
| Generational player points rank | 1 | 3 | usually top 3 |
| Top-1 points/60 | 5.012 | 5.128 | 7.151 |
| Top-5 mean points/60 | 4.878 | 4.885 | 5.808 |

Seed 42 D goal leaderboard before and after position-conditioned attempt
outcomes and scoring effects:

| Rank | Before: player | Goals | After: player | Goals |
| ---: | --- | ---: | --- | ---: |
| 1 | Sergey Petukhov | 34 | Sergey Petukhov | 23 |
| 2 | Charles Gay | 31 | Sami Seppanen | 21 |
| 3 | Artem Petrenko | 26 | Charles Gay | 19 |
| 4 | — | — | Artem Petrenko | 18 |
| 5 | — | — | Philippe Veilleux | 18 |

No D exceeds 23 goals in these final runs. D goal share is 0.41–0.66 percentage
points below the Reality DB central target, within the requested ±2 points.
Top-D points remain below the Reality DB mean, and top-1/top-5 P/60 also remain
low; those are the largest remaining star-production gaps.

## Danger, shot type, and save zones

The danger-tier model conditions on shooter position. Across the two seeds,
very-low plus low tiers account for 64.4–64.7% of D shots and 30.6–30.7% of
forward shots.

Seed 42 shot-type shares (sim / D2c):

| Position/type | Sim | D2c |
| --- | ---: | ---: |
| D wrist | 53.24% | 53.33% |
| D snap | 16.20% | 16.37% |
| D slap | 26.76% | 26.33% |
| D backhand | 2.65% | 2.79% |
| D tip/deflection | 1.15% | 1.18% |
| F wrist | 55.67% | 53.96% |
| F snap | 16.55% | 17.34% |
| F slap | 7.33% | 7.86% |
| F backhand | 9.12% | 9.47% |
| F tip/deflection | 11.34% | 11.37% |

The authored save-zone mix has no zone below 10%. Seed 42 zone shares and save
percentage differences from overall save percentage:

| Zone | Shot share | Save% delta |
| --- | ---: | ---: |
| Glove high | 25.19% | -0.68 points |
| Glove low | 18.51% | +0.46 points |
| Blocker high | 22.27% | -0.91 points |
| Blocker low | 18.52% | +0.66 points |
| Five-hole | 15.52% | +1.09 points |

Reality DB has shot-origin coordinates but no net-location data, so zone
probabilities are authored. Zone save rates stay within the requested ±2 points
of overall save percentage. Engine tests cover goalie zone ratings affecting
the matching shot zone.

## Assist playmaking weight

`assist_playmaking_weight` is a dimensionless exponent multiplier applied to
playmaking rating differences in 10-point units. At 0.45, a 10-point primary
assist advantage multiplies selection weight by `exp(0.45)`, about 1.57, before
the convex high-end term above 80; secondary assists use 0.65 times the weight.
The former 0.10 to 2.00 jump compensated for a flat linear response. With the
high-end curve in place, 2.00 would multiply weight by `exp(2)`, about 7.4, per
10-point advantage and overwhelm TOI. The current setting is 0.45.
