# D2d roster templates report (2026-27)

Generated 2026-12-21T04:17:55.192999+00:00. Season: 2026-27. 32 teams, 808 rostered players.

**Cap-hit proxy:** not available -- no contracts data source scraped yet (11/13 open item).
**Quality tier proxy:** rank by a multi-season (50/30/20 recency-weighted, last up to 3 seasons) composite value score -- production (points/60), on-ice xG% impact (mostly 5v5), PK TOI share, and TOI/GP (SKATER_INDEX_WEIGHTS, position-specific), shrunk toward the position mean below ~SKATER_SHRINKAGE_K games; GSAx/60 equivalent for goalies (~GOALIE_SHRINKAGE_K). Tier is assigned by FIXED LEAGUE-WIDE COUNTS (SKATER_TIER_SHARES/GOALIE_TIER_SHARES), not a percentile cutoff. NOT a fitted OVR.

Missing a quality-tier proxy entirely (shouldn't happen -- every roster player gets one, even a zero-data fallback): 0/808.
Zero qualifying MoneyPuck rows in the recency window (shrunk fully to replacement level -- see the list below): 4/808.
Missing an archetype blend (too few 2026-27 games to classify, see archetypes.py's current-season floor): 0/808.

## Players with no MoneyPuck data (quality proxy fell back to replacement level)

| Team | Player | Pos | Tier proxy | Games played (any season, outside the recency window) |
|---|---|---|---|---|
| COL | Maros Jedlicka | C | AHL and junior | 0 in-window |
| NJD | Ethan Edwards | D | AHL and junior | 0 in-window |
| TOR | Noah Chadwick | D | AHL and junior | 0 in-window |
| WSH | Ryan Chesley | D | AHL and junior | 0 in-window |

## Validation: real shutdown/top-4 D (the D2d review's explicit check)

| Player | Tier proxy | Percentile | Top-4-or-better? | Undervalued flag? |
|---|---|---|---|---|
| Jaccob Slavin | Top-four | 78 pct | yes | no |
| Chris Tanev | Third pair | 38 pct | **NO** | no |
| Jake McCabe | Second pair | 59 pct | **NO** | no |

**Overall: FAIL -- see above**

## Roster sizes by team

| Team | Roster size |
|---|---|
| ANA | 24 |
| BOS | 25 |
| BUF | 26 |
| CAR | 23 |
| CBJ | 24 |
| CGY | 26 |
| CHI | 27 |
| COL | 25 |
| DAL | 25 |
| DET | 24 |
| EDM | 27 |
| FLA | 23 |
| LAK | 23 |
| MIN | 24 |
| MTL | 25 |
| NJD | 27 |
| NSH | 23 |
| NYI | 26 |
| NYR | 31 |
| OTT | 23 |
| PHI | 24 |
| PIT | 25 |
| SEA | 27 |
| SJS | 24 |
| STL | 25 |
| TBL | 28 |
| TOR | 28 |
| UTA | 25 |
| VAN | 29 |
| VGK | 22 |
| WPG | 24 |
| WSH | 26 |

## Quality-tier-proxy distribution (league-wide, skaters)

| Tier proxy | Count |
|---|---|
| Generational | 3 |
| Elite | 27 |
| Star | 49 |
| Top-line | 148 |
| Middle-six | 180 |
| Depth | 180 |
| Fringe | 85 |
| Tweener | 15 |
| AHL and junior | 48 |

## Quality-tier-proxy distribution (league-wide, goalies)

| Tier proxy | Count |
|---|---|
| Elite | 4 |
| Star | 7 |
| Established No. 1 | 11 |
| Tandem / average starter | 20 |
| Quality backup | 15 |
| Backup | 12 |
| Fringe NHL / AHL starter | 4 |

## Remaining undervalued-role-player flags (post-fix)

**81 players** sit in a bottom quality-tier bucket despite a blended games-played total (across up to 3 recency-weighted seasons) at or above the high-workload bar -- worth a second look,
not a strong claim, since tiers are now fixed-count bands rather than a percentile cutoff. Marked `likely_undervalued_role_player: true` in the JSON.

| Team | Player | Pos | Tier proxy | Games played |
|---|---|---|---|---|
| ANA | Ville Husso | G | Backup | 44 |
| ANA | Sam Colangelo | R | Fringe | 61 |
| BOS | Jonathan Aspirot | D | Fringe | 69 |
| BUF | Sam Carrick | C | Fringe | 173 |
| BUF | Tyson Kozak | C | Fringe | 83 |
| BUF | Louis Crevier | D | Fringe | 134 |
| BUF | Matt Grzelcyk | D | Fringe | 151 |
| BUF | Zach Metsa | D | Fringe | 65 |
| BUF | Beck Malenstyn | L | Fringe | 188 |
| BUF | Justin Danforth | R | Fringe | 73 |
| CAR | Nicolas Deslauriers | L | Fringe | 79 |
| CBJ | Isac Lundeström | C | Fringe | 156 |
| CBJ | Jake Christiansen | D | Fringe | 132 |
| CBJ | Erik Gudbranson | D | Fringe | 75 |
| CBJ | Mikael Pyyhtia | L | Fringe | 60 |
| CBJ | Ryan Lomberg | L | Fringe | 158 |
| CGY | Martin Pospisil | C | Fringe | 134 |
| CGY | Yan Kuznetsov | D | Fringe | 91 |
| CGY | Adam Klapka | R | Fringe | 144 |
| CHI | Ryan Greene | C | Fringe | 112 |
| CHI | Luke Glendening | C | Fringe | 160 |
| CHI | Ethan Del Mastro | D | Fringe | 64 |
| CHI | Jordan Greenway | L | Fringe | 99 |
| CHI | Landon Slaggert | L | Fringe | 89 |
| COL | Noah Juulsen | D | Fringe | 109 |
| ... | (56 more in the JSON) | | | |

## Example team in full (sanity check) -- TOR

| Player | Pos | Age | Tier proxy (percentile) | Archetype (dominant / secondary) |
|---|---|---|---|---|
| Auston Matthews | C | 29 | Star (85 pct, 2026-27) | Sniper (70%) / Dynamic Playmaker (30%) |
| John Tavares | C | 36 | Middle-six (63 pct, 2026-27) | Sniper (68%) / Dynamic Playmaker (32%) |
| Jack Roslovic | C | 29 | Middle-six (62 pct, 2026-27) | Sniper (87%) / Net-Front Grinder (13%) |
| Colton Sissons | C | 32 | Depth (41 pct, 2026-27) | Matchup Forward (62%) / Grinder (38%) |
| Teddy Blueger | C | 32 | Depth (38 pct, 2026-27) | Speed Checker (58%) / Matchup Forward (42%) |
| Dakota Joshua | C | 30 | Depth (38 pct, 2026-27) | Power Forward (53%) / Grinder (47%) |
| Luke Haymes | C | 23 | AHL and junior (14 pct, 2025-26) | Sniper (80%) / Speed Checker (20%) |
| Darren Raddysh | D | 30 | Top-four (72 pct, 2026-27) | Offensive Rover (84%) / Point Shooter (16%) |
| Jake McCabe | D | 32 | Second pair (59 pct, 2026-27) | Shutdown D (58%) / Physical Stay-at-Home (42%) |
| Nick Blankenburg | D | 28 | Second pair (58 pct, 2026-27) | Offensive Rover (95%) / Puck-Mover (5%) |
| Morgan Rielly | D | 32 | Second pair (58 pct, 2026-27) | Puck-Mover (66%) / Offensive Rover (34%) |
| Oliver Ekman-Larsson | D | 35 | Second pair (50 pct, 2026-27) | Puck-Mover (75%) / Offensive Rover (25%) |
| Troy Stecher | D | 32 | Third pair (41 pct, 2026-27) | Shutdown D (66%) / Puck-Mover (34%) |
| Chris Tanev | D | 36 | Third pair (38 pct, 2026-27) | Shutdown D (97%) / Two-Way D (3%) |
| Dakota Mermis | D | 32 | Third pair (31 pct, 2026-27) | Point Shooter (74%) / Puck-Mover (26%) |
| Noah Chadwick | D | 21 | AHL and junior (10 pct, None) | Physical Stay-at-Home (86%) / Shutdown D (14%) |
| Cole McWard | D | 25 | AHL and junior (7 pct, 2026-27) | Puck-Mover (83%) / Physical Stay-at-Home (17%) |
| Marshall Rifai | D | 28 | AHL and junior (6 pct, 2026-27) | Physical Stay-at-Home (70%) / Point Shooter (30%) |
| Anthony Stolarz | G | 32 | Tandem / average starter (64 pct, 2026-27) | Positional (64%) / Hybrid (36%) |
| Sergei Bobrovsky | G | 38 | Quality backup (34 pct, 2026-27) | Hybrid (72%) / Positional (28%) |
| Nick Paul | L | 31 | Middle-six (48 pct, 2026-27) | Matchup Forward (56%) / Elite Two-Way (44%) |
| Gavin McKenna | L | 18 | Depth (36 pct, 2026-27) | Dynamic Playmaker (99%) / Sniper (1%) |
| Miles Wood | L | 31 | Depth (35 pct, 2025-26) | Sniper (66%) / Power Forward (34%) |
| Brandon Duhaime | L | 29 | Depth (29 pct, 2026-27) | Grinder (59%) / Matchup Forward (41%) |
| Kirill Marchenko | R | 26 | Star (79 pct, 2026-27) | Dynamic Playmaker (57%) / Net-Front Grinder (43%) |
| William Nylander | R | 30 | Top-line (74 pct, 2026-27) | Dynamic Playmaker (71%) / Cerebral Playmaker (29%) |
| Easton Cowan | R | 21 | Middle-six (48 pct, 2026-27) | Agitator (67%) / Net-Front Grinder (33%) |
| Zack MacEwen | R | 30 | Depth (29 pct, 2026-27) | Power Forward (92%) / Net-Front Grinder (8%) |

## Limitations

- Rosters come straight from the `rosters` clean table for 2026-27 (built from the live
  `/v1/roster` endpoint, per `reality`'s docstring) -- includes everyone currently rostered,
  not a fixed 23-man active roster; NHL roster-size rules aren't applied here.
- The quality-tier proxy is explicitly **not** an OVR model (02/03's composite and OVR weights
  are still open, tagged D3) -- treat the tier label as a rough sanity-check bucket, not a
  value judgment to slot-match on directly without review.
- **TOI/GP is total minutes per game, all situations** -- a proxy for coach trust/usage, not a
  real line/pair rank; moneypuck's season-summary file has no shift-level line assignment (that
  lives in `reality`'s `shifts` table, used by D2c's base-rates fit, not joined in here).
- **Tiers are fixed league-wide shares (SKATER_TIER_SHARES/GOALIE_TIER_SHARES), ranked across the
  current roster population only** -- the broader multi-season pool queried from MoneyPuck (anyone
  with a qualifying row, including players no longer rostered) is used only to estimate stable
  position-group replacement levels for shrinkage, never for the tier cutoff itself.
- **Each player's value blends up to 3 of his most recent seasons** (50/30/20 by recency,
  re-normalized for fewer), which assumes on-ice rates are reasonably stable across the blended
  window rather than correcting for any league-wide era shift between them.
- Full per-team, per-player detail (all 32 teams) is in the JSON; this report only prints one
  team in full plus league-wide summaries.
