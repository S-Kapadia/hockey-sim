# D2d prospect pools report (2026-27)

Generated 2026-12-16T03:03:28.188012+00:00. Season: 2026-27.
Draft years used: skaters 2022-2026, goalies 2021-2026.
Target pool size per 05: roughly 15-30 (pool hard limit is 30; this is a sanity target, not the hard cap).

Totals: 930 skater prospects, 142 goalie prospects across 32 teams.
Source mix: 586 draft-pick only, 106 endpoint only, 380 found in both (the live `/v1/prospects` endpoint and a recent draft pick agree).

## Pool size per team

| Team | Pool size | In target range? |
|---|---|---|
| ANA | 42 | **NO** |
| BOS | 29 | yes |
| BUF | 37 | **NO** |
| CAR | 44 | **NO** |
| CBJ | 30 | yes |
| CGY | 34 | **NO** |
| CHI | 33 | **NO** |
| COL | 28 | yes |
| DAL | 35 | **NO** |
| DET | 36 | **NO** |
| EDM | 25 | yes |
| FLA | 31 | **NO** |
| LAK | 34 | **NO** |
| MIN | 27 | yes |
| MTL | 43 | **NO** |
| NJD | 37 | **NO** |
| NSH | 40 | **NO** |
| NYI | 26 | yes |
| NYR | 37 | **NO** |
| OTT | 38 | **NO** |
| PHI | 28 | yes |
| PIT | 33 | **NO** |
| SEA | 41 | **NO** |
| SJS | 36 | **NO** |
| STL | 40 | **NO** |
| TBL | 34 | **NO** |
| TOR | 30 | yes |
| UTA | 38 | **NO** |
| VAN | 27 | yes |
| VGK | 27 | yes |
| WPG | 22 | yes |
| WSH | 30 | yes |

## Teams outside the target range

| Team | Pool size |
|---|---|
| FLA | 31 (above target) |
| CHI | 33 (above target) |
| PIT | 33 (above target) |
| CGY | 34 (above target) |
| LAK | 34 (above target) |
| TBL | 34 (above target) |
| DAL | 35 (above target) |
| DET | 36 (above target) |
| SJS | 36 (above target) |
| BUF | 37 (above target) |
| NJD | 37 (above target) |
| NYR | 37 (above target) |
| OTT | 38 (above target) |
| UTA | 38 (above target) |
| NSH | 40 (above target) |
| STL | 40 (above target) |
| SEA | 41 (above target) |
| ANA | 42 (above target) |
| MTL | 43 (above target) |
| CAR | 44 (above target) |

**Finding: 20/32 teams run over the 15-30 target, 0 run under.**
The draft-pick source has no signing-status signal -- `draft_picks` only knows a pick was made
and (via the landing-page join) whether that player ever reached the NHL, not whether a team
still actively considers a late-round pick from 4-5 years ago part of its system. A 5-year skater
window times 7 rounds is, before any exclusion, already ~35 picks/team league-wide, which is why
most teams land in the 30s-40s rather than 15-30: the real-world gap between "drafted and technically
still has rights held" and "an active prospect a GM tracks" isn't something this data can see.
Narrowing the draft-year window would shrink every pool uniformly rather than fix this -- a real fix
needs a signal this data doesn't have (e.g. whether the player ever signed an ELC, or is still with
an affiliated junior/college/AHL club), not a different cutoff year.

## UTA specifically (the D2 known issue this replaces)

UTA pool size: 38 (source mix: {'draft_pick': 38}). Built the same way as every other team here -- no special-case fallback file needed, since the live endpoint being empty for UTA just means the draft-pick source carries the whole pool, same mechanism as any other team whose endpoint result happens to be thin.

## Limitations

- **Exclusion is "ever dressed for an NHL game (any season) or on the current 2026-27 roster"** --
  a player who dressed briefly years ago and never stuck won't reappear as a prospect even though
  he's out of the NHL now; this matches 05's "callups are permanent" rule (once up, never back in
  the pool) rather than trying to model AHL demotions the real NHL doesn't have in this design.
- **Deduping picks with no linked `player_id` is name-based** (first+last name, case-insensitive) --
  weaker than the ID-based dedup used everywhere else; a name variant (accents, suffixes) could slip
  through as a duplicate. Picks with a linked `player_id` dedupe exactly.
- **Draft-pick-only entries have no birth_date** (draft_picks doesn't carry it -- only the endpoint
  and player landing pages do), so age can't be computed for them; see `source` per entry in the JSON.
- Pool sizes depend entirely on `draft_picks` coverage (2015-2026, confirmed in config) and whatever
  the live endpoint returned on the day it was scraped -- not re-verified against a second live pull.
