# 03b Sim Math Structure

Formulas for the shift-segment sim (03), with every parameter labelled:
- **[M] measured**: a real-world number taken from the Reality DB (11).
- **[T] tuned**: cannot be measured (our ratings are fictional); set by calibration so the spread of outcomes matches reality.

The equations below record the E2 implementation and its final calibrated
offsets. Remaining fit-sensitive targets are tracked for D3.

## Design rules
1. **Base rate x multipliers**: every rate is a measured league base rate shifted by player effects. Base rates fix the league totals; ratings only decide who gets what.
2. **Multiplicative (log or logit scale)**: effects combine cleanly and rates can never go negative.
3. **Centered on a reference**: composites enter as (value minus league reference). An average player leaves the base rate unchanged.
   Rating refs are the shot-weighted means of the initial generated league and
   are frozen in `params/tuned/gameplay.toml` for the save: “refs = shot-weighted
   means of the initial generated league, frozen”.
4. **Situation first**: base rates are looked up by game state (5v5, 5v4, 4v5, 4v4, 3v3, 5v3, empty net) and score state (leading, tied, trailing).

## Notation
- s = segment, dt = its length in seconds, state = game state, score = score state.
- Off_A = TOI-weighted on-ice offense index of team A (Shot Generation, Transition, Playmaking composites).
- Def_B = on-ice defense index of team B (Shot Suppression, Shot Blocking composites).
- Chem = realized chemistry profile of the on-ice units (O, D, Risk), from 02.

## 1. Deployment and segments
- **Per-player shift clocks**: every skater owns an independent clock, initialized from the fitted F/D shift duration and advanced only while that player is on the ice. Manpower changes do not reset or stop clocks. A player's shift ends only when that player actually leaves the ice; an expired clock for a player who stays is renewed without incrementing the player's shift count.
- A segment ends whenever an on-ice player's clock expires or another game event changes the on-ice group, so forward and D combinations mix naturally. Current all-situations mean shifts are about 45.1s for F (target 46.87s) and 47.7s for D (target 48.75s).
- Clock lengths apply an E2 residual correction of 1.05 for forwards and 1.08 for defensemen; PP1 then scales its clock by 1.15 and PP2 by 0.85. PK clocks use 48 seconds. These controls compensate for stints shortened by strength changes, goals and period ends; players who remain on ice keep their original shift count.
- Who is on ice: TOI share targets by line or pair rank and state [M], adjusted by coach deployment bias, matchups, risk tolerance and injuries [T].
- **Matchups**: coaches try to put shutdown units against the opponent's top line. The home team has last change, so its matchups land more often [T].
- **Score-driven deployment**: on top of score effects in base rates, trailing coaches shorten the bench toward top units and high-risk pairings late; leading coaches lean on low-risk units [T].
- **Controller seam (E2 decision):** `TeamController` stays unchanged and chooses
  line assignments. The deployment layer owns score, clock, manpower, matchup,
  injury-availability, and home-last-change context.

### E2 penalty box and special-team rules

- Each assessed penalty has its own player, start time, ID, type, and remaining
  duration. A minor ends when the power-play team scores; a double minor ends
  only its active two-minute half. Major penalties continue after goals, and a
  shorthanded goal never cancels a minor.
- Coincidental minors run their timers concurrently. When both teams have equal
  coincidental manpower, play is 4v4 and neither team receives a power play.
- A second active minor against a team creates a 5v3. A third is queued without
  a running clock until the first box spot opens; its timer starts then. At most two
  skaters per team serve active minors. Expiry processes all penalties due at
  the same game time together in start-time then penalty-ID order, and
  recomputes manpower after the full group is applied. Players released
  together return together.
- PP deployment selects the top two forward lines and corresponding defense
  pairs. PP1/PP2 unit credits use fitted rank-share targets 12.404%/6.343%; the
  gameplay parameter `power_play_top_pair_share=0.82` biases initial selection
  toward PP1, and PP shift clocks retain separate PP1/PP2 scaling.
- The PP side uses 5v4 or 5v3 model states; the short-handed side uses 4v5 or
  3v5 and deploys PK units in either state. The penalty box caps each side at
  two active penalties per box, with additional calls queued until the
  first box spot opens.
- PK units select two forwards and two defensemen by defensive/PK rating, then
  rotate on per-player 48-second clocks. Partial shifts that end with a penalty
  or period produce a measured all-situations PK mean of about 37.0 seconds,
  inside the 40s ±5s target. The final reports show the top PK players below
  2.9 PK minutes per player-game, under the 3.5-minute ceiling.

Final E2 calibration values in `params/tuned/gameplay.toml` are explicit
league-level corrections: `goal_logit_bias=-0.130` shifts all on-net goal log
odds, `power_play_goal_logit_bias=0.090` adds a PP-only goal-log-odds shift,
`penalty_rate_multiplier=1.03` scales penalty frequency, and
`attempt_volume_multiplier=1.05` scales expected attempt volume. Deployment and
high-end values are `power_play_top_pair_share=0.82`,
`shooter_high_end_scale=0.44`, and `assist_playmaking_weight=0.45`. These absorb
fit or implementation residuals while player effects remain centered; D3 may
retune them against Reality guardrails.

The D3 scoring-concentration calibration changed only the gameplay tunables:
`shooter_high_end_scale=0.00`, `goal_shooter_high_end_coefficient=0.14`,
`assist_playmaking_weight=1.10`, and `d_assist_share_factor=1.02`. The D factor
scales the fitted defender assist-share odds. Two-seed results and Reality
comparisons are recorded in the D3 calibration report.

## 2. Shot attempt rate (per team, per segment)
```
rate = base_rate(state, score)                                    [M]
     * exp(alpha * (attack - avg) / 10)                            [T]
     * exp(-alpha * (defence - avg) / 10)                          [T]
attempts in roughly 45-second segment ~ distribution around expected rate
```
Attack is the on-ice offence composite (forwards weighted more); defence is
the on-ice defence composite (defencemen weighted more). `avg` is the league
average of on-ice units. Start with alpha about 0.14: a 10-point advantage
multiplies attempts by about 1.15. Score effects live in the base rate table.
For E2, sample attempt counts from a Poisson distribution with this expected
value. Starting tunables in `params/tuned/gameplay.toml`: `alpha = 0.14`,
`g = 0.10`, `a_block = 0.10`, `a_accuracy = 0.10`, and danger-tier tilt
`0.10` per 10 rating points.

## 3. Shooter selection
```
scale_i = shooter_high_end_scale if ShotGen_i > ref else 1
h_i = max(0, (ShotGen_i - ref - 10) / 10)
r_i = g * 0.35 for D, otherwise g
weight_i = toi_share_i * shoot_tendency_i
           * exp(r_i * scale_i * (ShotGen_i - ref) / 10
                + r_i * shooter_high_end_scale * h_i^2)                   [T]
```
Here `g=0.55`, `shooter_high_end_scale=0.44`, and `ref=72.890`. Select D vs F
using the fitted defender attempt share (`0.33699`); then sample within that
position group. This high-end scale affects shooter selection. The goal model
and assist attribution have their own terms below.

## 4. Attempt outcome: blocked, missed, on net
```
p_blocked = base_block[state] * h(opponent Shot Blocking)        [M] base, [T] h
p_missed  = base_miss[state]  * h(shooter accuracy)              [M] base, [T] h
p_on_net  = 1 - p_blocked - p_missed
```

## 5. Danger tier and shot type
**5 danger tiers** (very low, low, medium, high, very high), built by binning real shots by MoneyPuck xG [M]. Cost is negligible.
```
P(tier) = softmax( base_tier_logits[state, context]               [M]
                   + d_off * (Off - ref) - d_def * (Def - ref)    [T]
                   + r * Risk_net )                               [T]
```
- Context: rush, rebound, cycle [M].
- Shot type (wrist, slap, snap, one-timer, tip, backhand) from tier + shooter archetype and tendencies [M] type mix, [T] archetype tilt.

## 6. Goal probability (on-net shot)
```
logit P(goal) = logit(base_p[danger_tier, shot_type])              [M]
              + pos_scale * 0.16 * (shooter_rating - avg) / 10      [T]
              + pos_scale * 0.16 * max(0,(shooter-80)/10)^2         [T]
              - 0.15 * (goalie_rating_for_save_zone - avg) / 10     [T]
              - 0.04 * (defence - avg) / 10                        [T]
              - 0.130 + (0.090 if state is 5v4)                    [T]
              + goalie_form                                        [T]
```
`pos_scale` is `0.5` for D and `1.0` for F. The shooter, goalie-zone and
defense reference values are frozen from the generated Year-1 league in
`params/tuned/gameplay.toml`: `72.890`, `75.889`, and `72.659`. They do not
recompute in later seasons. The PP offset currently applies to the 5v4 state;
5v3 uses its fitted base-rate state without that additional PP-only offset.
- Shot location selects the goalie save zone. Start with c about 0.04. Targets
  are about +3 percentage points of shooting percentage for an elite shooter
  and .920 save percentage for an elite goalie against a .905 average. Goalie
  form drifts within a game, with smaller swings for high Consistency.
- **Goalie form drifts within the game**: starts from a per-game draw (spread set by Composure), then moves after events. Goals against (especially soft, low-danger ones) push it down; big saves nudge it up. Size of the drift scaled by Composure and consistency [T]. Enables shaky nights and goalies getting pulled.
- E2 starting form values in `gameplay.toml`: spread `0.25`, event drift `0.02`. Higher Composure reduces the initial spread; higher Consistency reduces event drift. A soft goal against applies 1.5 times the ordinary negative drift.
- Rebound after a save: P(rebound) = base_rebound [M] x goalie Rebound Control [T]. A rebound is **not always a shot**: it resolves as an immediate high-danger attempt, a scramble (puck recovered by either team), or a whistle and faceoff [M] mix, [T] effects.
- Tuning targets: shooter sh% spread and repeatability, goalie sv% spread and repeatability [M].

## 7. Assists
- P(goal is assisted) [M].
- Primary assister: on-ice teammates weighted by TOI x exp(Playmaking) x pair chemistry x position factor [T]; D share of assists [M].
- Secondary assister: same, weaker playmaking weight [T].

## 8. Faceoffs
```
P(win) = logistic( p * (Faceoffs_C - Faceoffs_opponent) )   [T]
```
- Faceoffs per game and zone mix [M]. Tune p so center FO% spread matches reality (about 40 to 60%) [M].
- A won faceoff gives a small possession tilt to the segment's attempt rate [T].

## 9. Penalties and fights
```
segment_penalty_chance = base_rate[state]                          [M]
                       * player_discipline_and_physical_tendencies [T]
```
Agitators raise opponents' penalty rate.
- E2 starting penalty effects in `params/tuned/gameplay.toml`: multiply rate
  by `exp(-0.15 * (discipline - avg) / 10) * exp(0.10 * (physical_tendency -
  avg) / 10)`. Each on-ice Agitator raises the opponents' rate by about
  `0.15 * agitator_blend_weight`; sum contributions from on-ice Agitators.
- Drawn penalties weighted toward skilled, fast and Agitator players [T].
- Type mix: minor, double minor, major, fights, penalty shots, **coincidental minors (4v4)** [M].
- **Fights**: can be started by Agitators and Enforcers (temperament, physical play), with the opponent's willingness from his temperament and Fighting. Outcome from Fighting ratings [T]. Fighting majors are coincidental.
- Targets: PP opportunities per game, PIM distribution [M].

## 10. Other events (Poisson per segment)
Hits, hits taken, takeaways, giveaways, blocked shots: base per 60 [M] x exp(coefficient x relevant composite) [T].

## 11. Empty net
- Pull probability by time remaining and deficit [M].
- 6v5 attempt rates and EN goal rate [M].

## 12. Overtime and shootout
- Regular season: five-minute 3v3 sudden death, then a three-round shootout
  followed by sudden death rounds. Shootout shooter hands and shooting are
  compared with the goalie's Breakaway rating.
- Playoffs: full 20-minute 5v5 periods until a goal.
- 3v3 base rates [M].
- **Per-OT scoring rate** means OTs decided before a shootout divided by all
  regular-season games reaching OT. A 3v3 goal per five minutes remains a
  separate even-strength 3v3 rate [M]; the per-OT rate also counts an OT winner
  scored on a power play.
- Shooter, goalie-zone and defence references are the shot-weighted means of
  the initial generated league, frozen in `gameplay.toml` rather than recomputed
  for later seasons.
- `goal_logit_bias`, `power_play_goal_logit_bias`, `penalty_rate_multiplier`
  and `attempt_volume_multiplier` are calibration offsets. Revisit and retune
  them against D2c after engine/model changes in D3.
- Shootout: logit P(goal) = base_so [M] + shooter Breakaway/Finishing vs goalie Breakaway [T].
- E2 shootout starting coefficients in `params/tuned/gameplay.toml`: shooter
  `0.12` and goalie `0.12` per 10 rating points.
- Playoff OT: 5v5 rates.

## E2 implementation decisions
- Missing or low-sample D2c values fall back to the parent category, then to
  an authored default in `gameplay.toml`; each fallback logs a warning.
  Validation fails only if no usable fallback exists.
- The authored catch-all attempt rate default is 55 attempts per 60 minutes;
  it is used only if the requested D2c value and every parent category are
  missing or below sample threshold.
- Other D2c shot-chain fallback defaults are defender attempt share `0.34`,
  blocked share `0.25`, and missed share `0.22`. These are authored catch-all
  values only; fitted state or parent values take precedence.
- Danger share defaults to `0.20` per tier. Goal-rate defaults by ascending
  danger tier are `0.01355`, `0.02672`, `0.06338`, `0.12822`, `0.25846`,
  weighted pooled means from D2c. Rebound fallback is `0.08351`, the fitted
  D2c all-state rate.
- Additional E2 authored fallbacks/settings: assisted-goal share `0.9352`,
  faceoffs/game `56.54289`, penalty rate `2.5` per 60, PP opportunities `2.77838`
  per team/game, fights `0.231` per game, empty-net attempts `176.1` per 60,
  and empty-net goal rate `0.451`. Faceoff rating coefficient starts at `0.08`,
  coincidental-minor share at `0.05`, goalie-pull threshold at 100 seconds, and
  injury hazard at `0.002` per player per 60 seconds. The penalty-type fallback
  mix uses the fitted D2c type mix.
- Goalie starter/rest handling is a placeholder until E3 supplies schedule-aware
  back-to-back state. The schedule-aware back-to-back implementation and fatigue
  inputs are deferred to E3; associated calibration remains in D3.
- E2 uses a minimal deterministic 84-game placeholder schedule with repository
  support. It is temporary until E3 replaces it with the settled schedule work.
- Playoff OT uses continuous 20-minute 5v5 periods and is tested in the game
  engine; the season runner remains regular-season only.
- The long calibration report is a separate Gradle task:
  `./gradlew :core:calibrationReport`. `./gradlew build` runs the approximately
  50-game smoke test with loose gates, keeping routine builds short. Fresh
  full-season report-only runs use `engine/run-fresh-season.ps1`; the script
  runs `:cli:installDist`, prints the source commit hash, and records the
  season-result SHA-256 digest beside each seed report.
- Final report D3 work list (seeds 42 and 123456, 1,344 games each): regulation
  tie rates 17.49%/19.20% versus 22.37%; seed-42 shootout rate 5.28% versus
  7.36%; top-defenseman points 87/80 versus 91.83; EV top-three F share
  29.93%/29.89% versus 32.19%, and top-pair D share 36.64%/36.62% versus
  39.58%; top-one/top-five P/60 of 5.284/4.814 and 5.042/4.571 versus
  4.757/4.309. These remain D3 targets; E2 did not retune them.
- E3 deferrals: connect scheduled games to `League.advance`, replace the
  placeholder schedule and use it for back-to-back handling. Goalie
  back-to-back starts/fatigue remain for E3 implementation and D3 tuning. The
  save-zone mix remains authored in `params/authored/save_zone_mix.toml`; the
  Reality DB has shot origins but no save-zone labels to fit it from.
- Three Stars score skaters: goals 1.0, primary assists 0.7, secondary assists
  0.5, shots 0.075, blocks 0.05, plus/minus 0.15. Goalies receive +0.1/save
  and -0.75/goal against. Add a small winning-team bonus; break ties by player ID.
- The calibration smoke report shows all metric deltas. Its gate fails when
  goals/game, shots/game, or save percentage differs from D2c by more than 10%
  relative, or PP% by more than 5 percentage points.

## 13. Home ice, fatigue, injuries
- Home ice term [T], tuned so home win % matches reality [M].
- Goalie fatigue: back-to-back sv% drop [M], workload threshold [T].
- In-game injury hazard per segment: base [M] x physical play x age x proneness [T].

## Attribution and random streams
- Plus/minus follows NHL scoring rules: even-strength, shorthanded and
  empty-net goals count; power-play goals do not. Credit is determined from
  the shift segment in which the goal occurs.
- RNG is keyed by game and by player/subsystem, so changing one sampler does
  not reshuffle unrelated draws.

## Data requirements (scraping spec)
| Parameter | Metric | Likely source |
|---|---|---|
| Shift lengths | F and D shift length distribution | NHL API shift charts |
| TOI shares | TOI by line or pair rank, by state | NHL API, Natural Stat Trick style aggregates |
| Attempt base rates | Shot attempts per 60 by state and score state | MoneyPuck, NHL API play-by-play |
| D vs F attempt share | Share of attempts by position | MoneyPuck |
| Block and miss rates | Blocked and missed share of attempts by state | NHL API play-by-play |
| Danger tiers | Share of unblocked attempts per tier, by state and context | MoneyPuck (xG bins, rush and rebound flags) |
| Shot types | Type mix and goal rate per type | NHL API play-by-play |
| Goal rates | Goals per on-net shot by tier, type and state | MoneyPuck |
| Rebounds | Rebound rate after saves | MoneyPuck |
| Assists | Assisted share, D share of assists, A1 vs A2 | NHL API |
| Faceoffs | Per game, zone mix, FO% spread | NHL API |
| Penalties | Per 60 by state, type mix, fights, PP opportunities per game | NHL API play-by-play |
| Other events | Hits, takeaways, giveaways, blocks per 60 | NHL API |
| Empty net | Pull time distribution, 6v5 rates, EN goal rate | NHL API play-by-play |
| OT and SO | 3v3 rates, OT and SO frequency, SO success rate | NHL API |
| Home ice | Home win % | NHL API |
| Back-to-backs | Goalie sv% on back-to-backs | NHL API + schedule |
| Spreads to match | Shooter sh% spread and repeatability, goalie sv% spread, points distributions, FO% spread | Derived from the above |
# Shot and star calibration details

Danger-tier and on-net goal rates are fitted by shooter position. Defensemen
therefore use the `state / D / context / tier` distribution and
`state / D / shot type / tier` goal rate, with pooled state/type values as the
fallback; their attempts skew toward low danger and point shots. Shot-type
shares are fitted by shooter position and receive modest authored archetype
tilts. The save-zone mix is authored in `params/authored/save_zone_mix.toml`
because the Reality DB records shot origin, not net location. It represents
P(save zone | shot type, danger tier), with zones glove-high, glove-low,
blocker-high, blocker-low, and five-hole. Each share is at least 10%. Check
zone save percentages against overall within about two points, and test that a
weak glove rating increases goals on glove-zone shots.

Assists use `assist_playmaking_weight` as a dimensionless exponent
multiplier on playmaking rating differences in 10-point units. Secondary
assists apply a `0.65` factor; D candidates apply `1.5`, and their high-end
curve is doubled. Pair chemistry also multiplies weight. A 10-point primary
assist advantage for an F contributes `exp(assist_playmaking_weight)` before
the high-end and chemistry terms. Goal scoring uses `goal_shooter_coefficient`
in its linear term and `goal_shooter_high_end_coefficient` in the convex term
above rating 80; it does not use `shooter_high_end_scale`.
