# E2 two-seed calibration

Both regular-season runs use the fitted Reality DB targets and authored save-zone mix. Seed files: `seed42.sqlite` and `seed123456.sqlite`.

## League and usage

| Metric | Seed 42 | Seed 123456 | D2c target |
| --- | ---: | ---: | ---: |
| Goals per game, both teams | 6.084 | 6.138 | 6.105 |
| Shots on goal per game, both teams | 60.365 | 60.466 | 60.138 |
| Shooting percentage | 10.079% | 10.152% | 10.151% |
| Save percentage | 90.362% | 90.277% | 90.375% |
| PP conversion | 21.669% | 20.818% | 21.276% |
| Empty-net goals per game | 0.338 | 0.329 | 0.350 |
| Top-pair D TOI per player | 1,435.8 s | 1,437.6 s | 1,423.1 s |
| Top-pair D mean shift | 48.83 s | 48.72 s | 48.54 s |
| Rebound events | 6,134 (4.564/game) | 6,144 (4.571/game) | — |

Top-pair D usage is within 15 seconds of target TOI and 0.30 seconds of target shift length in both seeds.

## Defense scoring and star separation

| Metric | Seed 42 | Seed 123456 | D2c target |
| --- | ---: | ---: | ---: |
| D share of attempts | 33.45% | 33.72% | 33.70% |
| D shooting percentage | 4.97% | 5.07% | 5.25% |
| D share of goals | 14.55% | 14.79% | 14.65% |
| Top D goals | 23 | 22 | 26.14 mean |
| Top D points | 78 | 74 | 96.14 mean |
| Generational player points rank | 3 | 2 | usually top 3 |
| Top-1 points/60 | 4.883 | 4.905 | 7.151 |
| Top-5 mean points/60 | 4.745 | 4.781 | 5.808 |

Seed 42 D goal leaderboard before and after position-conditioned attempt outcomes and scoring effects:

| Rank | Before: player | Goals | After: player | Goals |
| ---: | --- | ---: | --- | ---: |
| 1 | Sergey Petukhov | 34 | Sergey Petukhov | 23 |
| 2 | Charles Gay | 31 | Sami Seppanen | 22 |
| 3 | Artem Petrenko | 26 | Charles Gay | 21 |
| 4 | — | — | Philippe Veilleux | 18 |
| 5 | — | — | Artem Petrenko | 16 |

No D exceeds 23 goals in these final runs. D goal share is within 0.14 percentage points of the Reality DB central target. Top-D points and top-1/top-5 P/60 remain below the Reality DB means; these are the largest remaining star-production gaps.

## Danger, shot type, and save zones

The danger-tier model conditions on shooter position. Very-low plus low tiers account for 65.3-65.4% of D shots and 30.5-30.6% of forward shots across the two seeds.

Shot-type shares (seed 42 / seed 123456; D2c target):

| Position/type | Sim | D2c |
| --- | ---: | ---: |
| D wrist | 53.28% / 52.64% | 53.33% |
| D snap | 16.14% / 16.40% | 16.37% |
| D slap | 26.79% / 27.12% | 26.33% |
| D backhand | 2.59% / 2.75% | 2.79% |
| D tip/deflection | 1.19% / 1.10% | 1.18% |
| F wrist | 55.59% / 55.15% | 53.96% |
| F snap | 16.66% / 16.72% | 17.34% |
| F slap | 7.32% / 7.50% | 7.86% |
| F backhand | 9.12% / 9.24% | 9.47% |
| F tip/deflection | 11.31% / 11.38% | 11.37% |

The authored save-zone mix has no zone below 10%. Save-zone shares and save percentage differences from overall (seed 42 / seed 123456):

| Zone | Shot share | Save% delta |
| --- | ---: | ---: |
| Glove high | 25.18% / 25.21% | -0.66 / -0.05 points |
| Glove low | 18.51% / 18.45% | +0.47 / +0.15 points |
| Blocker high | 22.44% / 22.10% | -0.77 / -0.86 points |
| Blocker low | 18.44% / 18.77% | +0.66 / +0.31 points |
| Five-hole | 15.44% / 15.47% | +0.84 / +0.74 points |

Reality DB has shot-origin coordinates but no net-location data, so zone probabilities are authored. Zone save rates stay within the requested +/-2 points of overall save percentage. Engine tests check that a weak glove rating increases goals on glove-zone shots.

## Assist playmaking weight

`assist_playmaking_weight` is a dimensionless exponent multiplier applied to playmaking rating differences in 10-point units. At 0.45, a 10-point primary assist advantage multiplies selection weight by `exp(0.45)`, about 1.57, before the convex high-end term above 80; secondary assists use 0.65 times the weight. The former 0.10 to 2.00 jump compensated for a flat linear response. With the high-end curve in place, 2.00 would multiply weight by `exp(2)`, about 7.4, per 10-point advantage and overwhelm TOI. The current setting is 0.45.
