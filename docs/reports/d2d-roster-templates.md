# D2d roster templates report (2026-27)

Generated 2026-12-16T04:09:16.294484+00:00. Season: 2026-27. 32 teams, 808 rostered players.

**Cap-hit proxy:** not available -- no contracts data source scraped yet (11/13 open item).
**Quality tier proxy:** percentile rank within position group from a composite index -- production, on-ice Corsi%, on-ice xGA suppression (blended absolute + team-relative), PK TOI share, and absolute 5v5 icetime (SKATER_INDEX_WEIGHTS, position-specific) for skaters; GSAx/60 for goalies. NOT a fitted OVR.

Missing a quality-tier proxy (no 2026-27 or 2025-26 production row -- usually a brand-new player with no prior NHL season): 9/808.
Missing an archetype blend (too few 2026-27 games to classify, see archetypes.py's current-season floor): 41/808.

## Validation: real shutdown/top-4 D (the D2d review's explicit check)

| Player | Tier proxy | Percentile | Top-4-or-better? | Undervalued flag? |
|---|---|---|---|---|
| Jaccob Slavin | Elite | 99 pct | yes | no |
| Chris Tanev | Top-line | 94 pct | yes | no |
| Jake McCabe | Top-line | 87 pct | yes | no |

**Overall: PASS**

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
| Generational | 7 |
| Elite | 23 |
| Star | 36 |
| Top-line | 113 |
| Middle-six | 157 |
| Depth | 174 |
| Fringe | 70 |
| Tweener | 48 |
| AHL and junior | 98 |

## Quality-tier-proxy distribution (league-wide, goalies)

| Tier proxy | Count |
|---|---|
| Generational | 1 |
| Elite | 5 |
| Established No. 1 | 13 |
| Tandem / average starter | 21 |
| Quality backup | 15 |
| Backup | 10 |
| Fringe NHL / AHL starter | 7 |
| AHL and junior depth | 1 |

## Remaining undervalued-role-player flags (post-fix)

**126 players** still sit in a bottom quality-tier bucket despite playing roughly the top 2/3 of games played (skaters) or top ~37% (goalies) among others in their own production
season. This count went *up* after the defensive-value fix below, for a reason worth being honest
about: the fallback rule now always picks each player's single fullest-games season (see
`SKATER_CANDIDATE_SQL`), so a high games-played number is no longer unusual -- it's closer to the
default. The flag is now a weaker signal than it was (it no longer reliably separates "trusted
regular" from "just played a lot because the alternative were worse" -- e.g. an 18-year-old
rookie on a thin team can trip it too) and should be read as "worth a second look", not a strong
claim. Marked `likely_undervalued_role_player: true` in the JSON.

| Team | Player | Pos | Tier proxy | Games played |
|---|---|---|---|---|
| ANA | Drew Helleson | D | Tweener | 60 |
| ANA | Tristan Luneau | D | AHL and junior | 33 |
| ANA | Jeff Malott | L | Tweener | 58 |
| ANA | Judd Caulfield | R | Fringe | 31 |
| BOS | Mark Kastelic | C | Fringe | 82 |
| BOS | Jonathan Aspirot | D | Fringe | 61 |
| BOS | Mason Lohrei | D | Fringe | 77 |
| BOS | Will Borgen | D | Fringe | 84 |
| BOS | Jeremy Swayman | G | Backup | 58 |
| BOS | Tanner Jeannot | L | Fringe | 77 |
| BUF | Jiri Kulich | C | Fringe | 62 |
| BUF | Louis Crevier | D | Fringe | 77 |
| BUF | Olen Zellweger | D | Fringe | 76 |
| BUF | Ukko-Pekka Luukkonen | G | Backup | 55 |
| BUF | Beck Malenstyn | L | Fringe | 81 |
| CAR | Sean Walker | D | Fringe | 82 |
| CAR | Nicolas Deslauriers | L | AHL and junior | 60 |
| CBJ | Isac Lundeström | C | Fringe | 79 |
| CBJ | Dante Fabbro | D | Fringe | 74 |
| CBJ | Jake Christiansen | D | AHL and junior | 68 |
| CBJ | Dmitri Voronkov | L | Fringe | 75 |
| CBJ | Ryan Lomberg | L | Tweener | 80 |
| CGY | Jonathan Castagna | C | AHL and junior | 31 |
| CGY | Andreas Englund | D | Fringe | 82 |
| CGY | Simon Nemec | D | Fringe | 68 |
| ... | (101 more in the JSON) | | | |

## Example team in full (sanity check) -- TOR

| Player | Pos | Age | Tier proxy (percentile) | Archetype (dominant / secondary) |
|---|---|---|---|---|
| Auston Matthews | C | 29 | Elite (99 pct, 2023-24) | Elite Two-Way (75%) / Dynamic Playmaker (25%) |
| John Tavares | C | 36 | Top-line (85 pct, 2025-26) | Cerebral Playmaker (63%) / Dynamic Playmaker (37%) |
| Dakota Joshua | C | 30 | Top-line (85 pct, 2023-24) | Grinder (56%) / Agitator (44%) |
| Teddy Blueger | C | 32 | Depth (67 pct, 2024-25) | Grinder (99%) / Matchup Forward (1%) |
| Colton Sissons | C | 32 | Depth (64 pct, 2023-24) | Grinder (99%) / Agitator (1%) |
| Jack Roslovic | C | 29 | Depth (60 pct, 2024-25) | Dynamic Playmaker (100%) / Elite Two-Way (0%) |
| Luke Haymes | C | 23 | Tweener (33 pct, 2025-26) | n/a (unclassified) |
| Chris Tanev | D | 36 | Top-line (94 pct, 2024-25) | Physical Stay-at-Home (100%) / Shutdown D (0%) |
| Jake McCabe | D | 32 | Top-line (87 pct, 2025-26) | Physical Stay-at-Home (100%) / Shutdown D (0%) |
| Oliver Ekman-Larsson | D | 35 | Middle-six (82 pct, 2023-24) | Two-Way D (74%) / Shutdown D (26%) |
| Darren Raddysh | D | 30 | Middle-six (75 pct, 2023-24) | Offensive Rover (100%) / Puck-Mover (0%) |
| Nick Blankenburg | D | 28 | Depth (69 pct, 2025-26) | Puck-Mover (98%) / Offensive Rover (2%) |
| Morgan Rielly | D | 32 | Depth (62 pct, 2024-25) | Puck-Mover (96%) / Point Shooter (4%) |
| Dakota Mermis | D | 32 | Fringe (44 pct, 2023-24) | Puck-Mover (98%) / Shutdown D (2%) |
| Troy Stecher | D | 32 | Tweener (34 pct, 2024-25) *(flagged -- see above)* | Shutdown D (100%) / Physical Stay-at-Home (0%) |
| Cole McWard | D | 25 | AHL and junior (0 pct, 2025-26) | n/a (unclassified) |
| Noah Chadwick | D | 21 | n/a (no production row) | n/a (unclassified) |
| Marshall Rifai | D | 28 | n/a (no production row) | n/a (unclassified) |
| Anthony Stolarz | G | 32 | Elite (98 pct, 2024-25) | Positional (84%) / Athletic (16%) |
| Sergei Bobrovsky | G | 38 | Tandem / average starter (74 pct, 2023-24) | Athletic (99%) / Hybrid (1%) |
| Nick Paul | L | 31 | Middle-six (81 pct, 2023-24) | Matchup Forward (89%) / Grinder (11%) |
| Miles Wood | L | 31 | Fringe (46 pct, 2023-24) *(flagged -- see above)* | Agitator (94%) / Grinder (6%) |
| Gavin McKenna | L | 18 | Fringe (45 pct, 2026-27) *(flagged -- see above)* | Sniper (100%) / Dynamic Playmaker (0%) |
| Brandon Duhaime | L | 29 | Fringe (43 pct, 2025-26) *(flagged -- see above)* | Grinder (80%) / Grinder (20%) |
| Kirill Marchenko | R | 26 | Top-line (89 pct, 2024-25) | Elite Two-Way (96%) / Dynamic Playmaker (4%) |
| William Nylander | R | 30 | Middle-six (83 pct, 2024-25) | Dynamic Playmaker (98%) / Cerebral Playmaker (2%) |
| Easton Cowan | R | 21 | AHL and junior (29 pct, 2025-26) *(flagged -- see above)* | Speed Checker (91%) / Power Forward (9%) |
| Zack MacEwen | R | 30 | AHL and junior (15 pct, 2023-24) | Power Forward (77%) / Agitator (23%) |

## Limitations

- Rosters come straight from the `rosters` clean table for 2026-27 (built from the live
  `/v1/roster` endpoint, per `reality`'s docstring) -- includes everyone currently rostered,
  not a fixed 23-man active roster; NHL roster-size rules aren't applied here.
- The quality-tier proxy is explicitly **not** an OVR model (02/03's composite and OVR weights
  are still open, tagged D3) -- treat the tier label as a rough sanity-check bucket, not a
  value judgment to slot-match on directly without review.
- **Absolute 5v5 icetime is a proxy for "top pair/top-6" deployment, not a real line/pair
  rank** -- moneypuck's season-summary file has no shift-level line assignment (that lives in
  `reality`'s `shifts` table, used by D2c's base-rates fit, not joined in here).
- **The team-relative half of suppression is computed against teammates in the same
  team+position+season bucket**, which can be a small sample (a team might have only 4-6
  qualifying D) -- weighted at 30% of the suppression component precisely because it's noisier
  and can penalize a great defender for having good teammates (see the Slavin case).
- **Each player's representative season is chosen independently** (whichever of {2026-27, last 3
  completed} he played the most games in) -- the position-group comparison pool therefore mixes
  seasons, which assumes on-ice rates are reasonably stable across 2023-24 through 2026-27 rather
  than correcting for any league-wide era shift between them.
- Full per-team, per-player detail (all 32 teams) is in the JSON; this report only prints one
  team in full plus league-wide summaries.
