# 08 Coaches

Reads: team results, projections, retired players. Writes: Coach, CoachSeasonStats, Transaction (hire / fire).

## Staff
Each team has a head coach, assistants, and a goalie coach.

## Ratings and effects
| Rating | Effect |
|---|---|
| System | Continuous offensive to defensive. Shifts xGF/xGA tradeoff and D activation (03) |
| PP / PK | Special teams rates (03) |
| Development | Development formula term (04) |
| Goalie development | Goalie coach only, goalie development (04) |
| Deployment bias | Trusts veterans vs gives young players minutes |
| Line stability | How often lines get shuffled |

## Coaching style
Each head coach has one style. The style is the **main influence on team building**: the front office drafts, trades and signs to fit it (09). A coaching change shifts the whole team's priorities.

Effects:
- Line builder gives a small bonus to lines that fit the style.
- Players who fit get a small morale boost (coach fit, 02).
- Team values fitting archetypes more in trades, free agency and the draft (positional and style need).
- Sets defaults for the system rating (offense vs defense), D activation and risk tolerance.

| Style | Feel | System defaults |
|---|---|---|
| Speed and Transition (ST) | Rush hockey, quick exits | Offensive, high activation, medium-high risk |
| Heavy Forecheck (HF) | Cycle, hits, wear teams down | Balanced, low activation, medium risk |
| Possession (PO) | Control the puck, few turnovers | Balanced-offensive, medium activation, low risk |
| Defensive Structure (DS) | Low event, trap-like | Defensive, low activation, very low risk |
| Run and Gun (RG) | All offense | Very offensive, very high activation, very high risk |
| Balanced (BA) | No strong lean, fits most rosters | Balanced, medium activation, medium risk |
| Shot Volume (SV) | Point shots and net-front traffic | Offensive, medium activation, medium risk |
| High Press (HP) | Aggressive pressure all over the ice | Balanced, medium-high activation, medium-high risk |
| Old-School Physical (OP) | Size, toughness, intimidation | Defensive-balanced, low activation, low-medium risk |

### Archetype fit by style
+++ ideal, ++ strong fit, + fit, 0 neutral, - poor fit, -- bad fit, --- clash.

| Archetype | ST | HF | PO | DS | RG | BA | SV | HP | OP |
|---|---|---|---|---|---|---|---|---|---|
| Dynamic Playmaker | +++ | -- | + | --- | +++ | + | 0 | + | --- |
| Cerebral Playmaker | + | - | +++ | 0 | ++ | + | + | 0 | -- |
| Sniper | + | 0 | + | -- | +++ | + | +++ | 0 | - |
| Power Forward | 0 | +++ | + | 0 | + | + | ++ | + | +++ |
| Elite Two-Way | + | + | ++ | +++ | 0 | +++ | + | ++ | 0 |
| Matchup Forward | - | + | + | +++ | --- | + | 0 | ++ | + |
| Net-Front Grinder | -- | ++ | 0 | 0 | 0 | 0 | +++ | 0 | + |
| Grinder | - | +++ | -- | + | --- | 0 | 0 | + | ++ |
| Speed Checker | +++ | + | - | + | 0 | 0 | - | +++ | 0 |
| Agitator | 0 | ++ | -- | 0 | - | 0 | 0 | + | +++ |
| Enforcer | --- | 0 | --- | - | --- | -- | - | -- | +++ |
| Offensive Rover | +++ | -- | ++ | --- | +++ | + | + | 0 | --- |
| Puck-Mover | ++ | 0 | +++ | 0 | + | + | + | + | - |
| Point Shooter | 0 | + | 0 | 0 | + | + | +++ | 0 | + |
| Two-Way D | + | + | + | ++ | 0 | +++ | + | + | 0 |
| Shutdown D | 0 | + | 0 | +++ | -- | + | 0 | ++ | + |
| Physical Stay-at-Home | --- | +++ | -- | + | --- | 0 | 0 | 0 | +++ |
| Positional G | 0 | + | + | +++ | - | + | + | 0 | + |
| Athletic G | + | 0 | 0 | - | +++ | 0 | 0 | + | 0 |
| Hybrid G | + | + | + | + | + | ++ | + | + | + |

### Fit is a modifier, quality comes first
- Team value of a player = consensus value (quality, age, contract, projection) x (1 + fit modifier).
- Starting fit modifiers (tunable): +++ +12%, ++ +8%, + +4%, 0 none, - -4%, -- -8%, --- -12%.
- So fit only tips the balance between players of similar quality. An Old-School Physical coach still wants a 95 OVR Dynamic Playmaker; he just values him about 12% less than a Run and Gun team would.
- On-ice effects of fit (line builder bonus, morale) are smaller still.

Balanced is the safe style: few strong fits, almost no clashes. Run and Gun and Old-School Physical are the most polarizing.

## Coach development
Mostly static. Small changes only.

Improvement:
- **Coaching leaders**: assistants under a strong head coach slowly pick up some of his strengths (coaching tree).
- **Postseason experience**: deep playoff runs add a little, mainly to in-game ratings (deployment, special teams).
- **Early-career experience**: slight gains in the first few seasons.

Decline:
- **Bad experiences**: playoff collapses (blown series leads, early exits as a heavy favourite), disastrous seasons vs projection, and firings dent his ratings slightly. Repeated bad experiences stack; a good stretch slowly recovers some of it.
- **Stale message**: long tenure with one team slowly reduces his effect as players tune him out. Resets on a new job.
- **Age**: slight decline in the late 60s.

## Tracked stats
W-L-OTL, points %, playoff record, Cups, Jack Adams wins, teams coached, development track record (average dev delta of players under him).

## Coaching trends (era generator)
When a team hires, style preference tilts slightly toward recent champions'
styles — strongest for the last Cup winner, fading over the following few
seasons. A run of one style's champions gradually pulls the league toward an
era of that style, until another style wins and starts pulling it elsewhere.
Small effect per hire, but compounding across the league is what lets eras
emerge (11) instead of styles staying at a fixed mix forever.

## Hiring and firing
- Firing hazard rises with underperformance vs preseason projection, scaled by GM patience (09). Also tenure.
- Mid-season firings possible.
- Hiring pool: unemployed coaches, assistants ready for promotion, retired players.
- Fired coaches can be recycled elsewhere.
- Coaches retire by age.

## Player to coach pipeline
- A retired player with high leadership and hockey IQ has a chance to become an assistant within 0 to 3 years.
- After a few seasons as an assistant, he becomes a head coach candidate.
- His playing profile seeds his ratings: a former shutdown D leans defensive, a former PP quarterback has strong PP.

## Awards
Jack Adams (10).
