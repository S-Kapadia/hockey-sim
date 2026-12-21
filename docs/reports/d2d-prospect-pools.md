# D2d prospect pools report (2026-27)

Generated 2026-12-21T04:58:47.579284+00:00. Season: 2026-27.
Draft years used: skaters 2022-2026, goalies 2021-2026.
Target pool size per 05: roughly 15-30 (hard limit is 30, now enforced -- see Validation below).

Totals: 717 skater prospects, 115 goalie prospects across 32 teams.
Source mix: 432 draft-pick only, 78 endpoint only, 322 found in both (the live `/v1/prospects` endpoint and a recent draft pick agree).

## Validation: 30-prospect hard cap (the D2d review's explicit check)

**0/32 teams over the 30-prospect hard cap.**
**Overall: PASS**

League-rule drops applied, totals across all 32 teams:

| Rule | Dropped |
|---|---|
| Pool-window expired (4 seasons since draft for skaters, 6 for goalies) | 128 |
| CHL rights lapsed (WHL/OHL/QMJHL, unsigned 2+ seasons after draft) | 72 |
| Hard-cap overflow (kept top 30 by draft position) | 33 |

(A pick matching more than one rule is counted once, under whichever rule is checked first --
pool-window, then CHL, then hard cap.)

## Pool size per team

| Team | Pool size | In target range? |
|---|---|---|
| ANA | 30 | yes |
| BOS | 25 | yes |
| BUF | 26 | yes |
| CAR | 27 | yes |
| CBJ | 22 | yes |
| CGY | 26 | yes |
| CHI | 25 | yes |
| COL | 25 | yes |
| DAL | 30 | yes |
| DET | 28 | yes |
| EDM | 21 | yes |
| FLA | 27 | yes |
| LAK | 26 | yes |
| MIN | 22 | yes |
| MTL | 29 | yes |
| NJD | 30 | yes |
| NSH | 30 | yes |
| NYI | 22 | yes |
| NYR | 30 | yes |
| OTT | 30 | yes |
| PHI | 23 | yes |
| PIT | 29 | yes |
| SEA | 30 | yes |
| SJS | 24 | yes |
| STL | 30 | yes |
| TBL | 27 | yes |
| TOR | 25 | yes |
| UTA | 26 | yes |
| VAN | 20 | yes |
| VGK | 22 | yes |
| WPG | 20 | yes |
| WSH | 25 | yes |

## Teams outside the target range

None -- every team landed in the 15-30 target range.

**Finding: 0/32 teams still run over the 15-30 *sanity target* (distinct from the hard cap above, which every team now respects), 0 run under.**
The pool-window and CHL-lapse rules removed a real chunk of the original over-count (see the drop
table above), and the hard cap now clips whatever's left -- but clipping to exactly 30 by draft
position isn't the same as a team's pool genuinely settling in the 15-30 *comfort* zone on its own.
A team sitting at 30 here mostly reflects "still within the legal pool window, kept by the hard
cap", not necessarily "this team's realistic, actively-tracked prospect count" -- that finer
distinction still needs a signal this data doesn't have (e.g. whether a player ever signed an ELC).

## UTA specifically (the D2 known issue this replaces)

UTA pool size: 26 (source mix: {'draft_pick': 26}). Built the same way as every other team here -- no special-case fallback file needed, since the live endpoint being empty for UTA just means the draft-pick source carries the whole pool, same mechanism as any other team whose endpoint result happens to be thin.

## Limitations

- **The pool-window and CHL-lapse rules only ever apply to draft-pick-sourced entries** -- an
  endpoint-only entry (no linked draft pick) has no `draft_year` or `amateur_league` to check
  against, so it's immune to both and only removable by the hard-cap trim (where it sorts last,
  having no draft position either).
- **CHL-lapse uses `player_id IS NULL` as "unsigned"** -- same convention as everywhere else in
  this codebase (never got an NHL landing page). A CHL pick who signed but whose landing page
  wasn't captured for some other reason would be misread as lapsed; not expected to be common.
- **Hard-cap trimming sorts purely by `draft_overall_pick`** -- it doesn't know which prospects a
  real GM would actually protect (a league rule proxy, not a value judgment); a highly-regarded
  late-round steal would be cut before a bust taken in an earlier round.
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
