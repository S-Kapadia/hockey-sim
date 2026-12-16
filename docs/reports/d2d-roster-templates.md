# D2d roster templates report (2026-27)

Generated 2026-12-16T02:55:41.419255+00:00. Season: 2026-27. 32 teams, 808 rostered players.

**Cap-hit proxy:** not available -- no contracts data source scraped yet (11/13 open item).
**Quality tier proxy:** percentile rank within position group from a simple production index (points/60 + on-ice Corsi% for skaters, GSAx/60 for goalies); NOT a fitted OVR.

Missing a quality-tier proxy (no 2026-27 or 2025-26 production row -- usually a brand-new player with no prior NHL season): 13/808.
Missing an archetype blend (too few 2026-27 games to classify, see archetypes.py's current-season floor): 41/808.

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
| Generational | 6 |
| Elite | 17 |
| Star | 29 |
| Top-line | 89 |
| Middle-six | 124 |
| Depth | 147 |
| Fringe | 78 |
| Tweener | 65 |
| AHL and junior | 167 |

## Quality-tier-proxy distribution (league-wide, goalies)

| Tier proxy | Count |
|---|---|
| Generational | 1 |
| Elite | 5 |
| Established No. 1 | 12 |
| Tandem / average starter | 16 |
| Quality backup | 14 |
| Backup | 11 |
| Fringe NHL / AHL starter | 10 |
| AHL and junior depth | 4 |

## Known bias: offense-weighted proxy undervalues defensive/role specialists

**Flag -- 193 players** sit in a bottom quality-tier bucket despite playing roughly the top 2/3 of games played (skaters) or top ~37% (goalies) among others in their own production
season (scaled for 2026-27's partial season) -- heavy real-NHL minutes despite a low tier is itself evidence the tier is wrong for these
players, not that they're fringe talent. The index (points/60 + Corsi% for skaters, GSAx/60
for goalies) is offense/possession-weighted and has no proxy for matchup/shutdown defensive
value, faceoffs, or PK specialization, so it systematically underrates those roles. Marked
`likely_undervalued_role_player: true` in the JSON -- do not slot-match purely on tier_proxy
for these players without a human look.

| Team | Player | Pos | Tier proxy | Games played |
|---|---|---|---|---|
| ANA | Tim Washe | C | AHL and junior | 31 |
| ANA | Drew Helleson | D | Fringe | 25 |
| ANA | Ville Husso | G | Fringe NHL / AHL starter | 11 |
| ANA | Lukas Dostal | G | Fringe NHL / AHL starter | 18 |
| ANA | Alex Killorn | L | Fringe | 33 |
| BOS | Mark Kastelic | C | Tweener | 30 |
| BOS | Marat Khusnutdinov | C | AHL and junior | 30 |
| BOS | Nikita Zadorov | D | AHL and junior | 29 |
| BOS | Will Borgen | D | AHL and junior | 29 |
| BOS | Tanner Jeannot | L | Fringe | 29 |
| BUF | Josh Norris | C | Fringe | 30 |
| BUF | Matt Grzelcyk | D | Fringe | 68 |
| BUF | Louis Crevier | D | AHL and junior | 25 |
| BUF | Braden Schneider | D | AHL and junior | 31 |
| BUF | Beck Malenstyn | L | AHL and junior | 31 |
| CAR | Jaccob Slavin | D | Fringe | 31 |
| CBJ | Cole Sillinger | C | Fringe | 29 |
| CBJ | Sean Monahan | C | Fringe | 24 |
| CGY | Yegor Sharangovich | C | Fringe | 34 |
| CGY | Jonathan Castagna | C | Tweener | 31 |
| CGY | Mikael Backlund | C | AHL and junior | 32 |
| CGY | Yan Kuznetsov | D | Fringe | 33 |
| CGY | Andreas Englund | D | AHL and junior | 25 |
| CGY | Zach Whitecloud | D | AHL and junior | 34 |
| CGY | Jake Middleton | D | AHL and junior | 34 |
| ... | (168 more in the JSON) | | | |

## Example team in full (sanity check) -- TOR

| Player | Pos | Age | Tier proxy (percentile) | Archetype (dominant / secondary) |
|---|---|---|---|---|
| Auston Matthews | C | 29 | Top-line (94 pct, 2026-27) | Elite Two-Way (75%) / Dynamic Playmaker (25%) |
| Jack Roslovic | C | 29 | Middle-six (83 pct, 2026-27) | Dynamic Playmaker (100%) / Elite Two-Way (0%) |
| John Tavares | C | 36 | Middle-six (73 pct, 2026-27) | Cerebral Playmaker (63%) / Dynamic Playmaker (37%) |
| Dakota Joshua | C | 30 | Fringe (48 pct, 2026-27) | Grinder (56%) / Agitator (44%) |
| Luke Haymes | C | 23 | Tweener (35 pct, 2025-26) | n/a (unclassified) |
| Colton Sissons | C | 32 | AHL and junior (18 pct, 2026-27) *(flagged -- see above)* | Enforcer (99%) / Agitator (1%) |
| Teddy Blueger | C | 32 | AHL and junior (13 pct, 2026-27) *(flagged -- see above)* | Enforcer (99%) / Matchup Forward (1%) |
| Darren Raddysh | D | 30 | Top-line (90 pct, 2026-27) | Offensive Rover (100%) / Puck-Mover (0%) |
| Morgan Rielly | D | 32 | Middle-six (80 pct, 2026-27) | Puck-Mover (96%) / Point Shooter (4%) |
| Nick Blankenburg | D | 28 | Depth (67 pct, 2026-27) | Puck-Mover (98%) / Offensive Rover (2%) |
| Dakota Mermis | D | 32 | Depth (55 pct, 2026-27) | Puck-Mover (98%) / Shutdown D (2%) |
| Troy Stecher | D | 32 | Fringe (47 pct, 2026-27) *(flagged -- see above)* | Shutdown D (100%) / Physical Stay-at-Home (0%) |
| Oliver Ekman-Larsson | D | 35 | Tweener (32 pct, 2026-27) *(flagged -- see above)* | Two-Way D (74%) / Shutdown D (26%) |
| Jake McCabe | D | 32 | AHL and junior (14 pct, 2026-27) *(flagged -- see above)* | Physical Stay-at-Home (100%) / Shutdown D (0%) |
| Chris Tanev | D | 36 | AHL and junior (2 pct, 2026-27) | Physical Stay-at-Home (100%) / Shutdown D (0%) |
| Cole McWard | D | 25 | AHL and junior (1 pct, 2025-26) | n/a (unclassified) |
| Noah Chadwick | D | 21 | n/a (no production row) | n/a (unclassified) |
| Marshall Rifai | D | 28 | n/a (no production row) | n/a (unclassified) |
| Anthony Stolarz | G | 32 | Tandem / average starter (68 pct, 2026-27) | Positional (84%) / Athletic (16%) |
| Sergei Bobrovsky | G | 38 | Backup (39 pct, 2026-27) *(flagged -- see above)* | Athletic (99%) / Hybrid (1%) |
| Gavin McKenna | L | 18 | Middle-six (84 pct, 2026-27) | Sniper (100%) / Dynamic Playmaker (0%) |
| Miles Wood | L | 31 | AHL and junior (28 pct, 2025-26) *(flagged -- see above)* | Agitator (94%) / Grinder (6%) |
| Nick Paul | L | 31 | AHL and junior (24 pct, 2026-27) *(flagged -- see above)* | Matchup Forward (89%) / Enforcer (11%) |
| Brandon Duhaime | L | 29 | AHL and junior (12 pct, 2026-27) *(flagged -- see above)* | Grinder (80%) / Enforcer (20%) |
| Kirill Marchenko | R | 26 | Top-line (87 pct, 2026-27) | Elite Two-Way (96%) / Dynamic Playmaker (4%) |
| William Nylander | R | 30 | Middle-six (78 pct, 2026-27) | Dynamic Playmaker (98%) / Cerebral Playmaker (2%) |
| Easton Cowan | R | 21 | Depth (69 pct, 2026-27) | Speed Checker (91%) / Power Forward (9%) |
| Zack MacEwen | R | 30 | Depth (60 pct, 2026-27) | Power Forward (77%) / Agitator (23%) |

## Limitations

- Rosters come straight from the `rosters` clean table for 2026-27 (built from the live
  `/v1/roster` endpoint, per `reality`'s docstring) -- includes everyone currently rostered,
  not a fixed 23-man active roster; NHL roster-size rules aren't applied here.
- The quality-tier proxy is explicitly **not** an OVR model (02/03's composite and OVR weights
  are still open, tagged D3) -- treat the tier label as a rough sanity-check bucket, not a
  value judgment to slot-match on directly without review.
- Full per-team, per-player detail (all 32 teams) is in the JSON; this report only prints one
  team in full plus league-wide summaries.
