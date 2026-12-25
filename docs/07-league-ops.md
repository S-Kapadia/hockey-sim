# 07 League Ops

Reads: Team, Game results, contracts. Writes: Season, Game schedule, standings, playoff bracket, Rivalry, Captaincy, RetiredNumber, InternationalTournament.

## Season calendar
Full state machine and calendar model in 14.
1. Preseason: prospect pool decisions, captains, lines, projections
2. Regular season: 84 games, early October to mid April, on real dates
3. Olympic break in February (Olympic years only)
4. Trade deadline (early March)
5. Playoffs: 16 teams, divisional format, best-of-7
6. Awards
7. Draft lottery, then draft
8. Buyout window
9. Free agency (July 1)
10. Offseason: development, aging, retirement, coach changes
11. World Juniors runs over the holidays during the season

## Schedule
Every game gets a real date (with weekday) and a start time slot (afternoon or evening). No time zones.

Constraints:
- Division: each of 7 opponents 4 times (2 home, 2 away), 28 games.
- Same-conference, outside-division: each of 8 opponents 3 times, 24 games. Each team has 12 home and 12 away games across these opponents. For each pair, deterministically choose which team hosts twice; reverse that choice the next season.
- Inter-conference: each of 16 opponents twice (1 home, 1 away), 32 games.
- 42 home and 42 away per team.
- No team plays twice in a day.
- 12–16 back-to-backs per team; hard maximum 18. Never 3 games in 3 days.
- Home stands and road trips up to 7 games.
- Weekday shares: Tuesday, Thursday and Saturday heavy; Monday and Wednesday light; some Sunday and Monday matinees. Each weekday share must be within ±3 percentage points of its authored target.
- Breaks: no games December 23–25; configurable February midseason and Olympic breaks below.

Approach: heuristic generator first (fill weeks with target daily game counts, repair constraint violations). It improves over time. Optional MIP version later (same type of model as the FIFA scheduling project).

### Implemented schedule, standings, and playoffs (E3)

`SeasonScheduleGenerator` creates the deterministic 84-game, 1,344-row schedule
from the matchup matrix and authored date constraints. `SeasonScheduleValidator`
checks matchup totals, home/away balance, rest, blocked dates, weekday targets,
and trip lengths. Schedule rows persist by season; reopening verifies the
existing schedule against the deterministic generated schedule. The league
runner processes each date's games in stable game-ID order and checkpoints the
calendar after the date batch.

Standings are recomputed from persisted results and use W-L-OTL, points, L10,
and this tiebreak order: points; fewer games played; regulation wins;
regulation-plus-overtime wins; total wins; head-to-head points with the extra
home game excluded for odd series; goal differential; goals for; stable final
key. Playoffs use divisional/wild-card seeding, best-of-seven series, a
2-2-1-1-1 home pattern, and continuous sudden-death overtime without shootouts.

`GoalieStartPolicy` uses prior persisted starts on resume, an 80% backup choice
for the second game of a back-to-back, a 3-start workload trigger, and an 18%
random rest chance. The fatigue logit remains provisional for D3 fitting.

### Injuries and emergency signings (E3)

Injury duration bands are authored placeholders: 50% 1–6 days, 35% 7–21,
12% 22–60, and 3% 61–180. Injuries lasting at least 7 days place the player on
IR. When a team cannot dress 2 goalies, 6 defensemen, and 12 forwards, it
promotes healthy reserves, then signs an eligible FA of the needed position to
a one-year league-minimum placeholder deal. When the injured IR player returns,
the emergency signee is removed from that team's roster and returned to the FA
pool; the signing and return are both recorded. E3 applies no cap or waiver
effects.

The injury placeholder is explicitly uncalibrated. D3 owns fitting both injury
rate and duration from Reality data; E4 owns the injury model integration.

Playoff scheduling: series games every other day or so, with occasional back-to-backs, dates generated per round. Series are best-of-7 with a 2-2-1-1-1 home pattern. Playoff games use continuous 20-minute 5v5 sudden-death overtime periods; no shootout.

## Standings
W-L-OTL, points, last 10 games (L10), and no streak tracking. Tiebreakers, in order: points; fewer games played (mid-season); regulation wins; regulation + OT wins (shootout wins excluded); total wins; head-to-head points (for odd-numbered series, exclude the extra home game of the team that had more); goal differential; goals for; then a deterministic final key.

## Default season calendar and configurable windows
For 2026–27, the regular season starts Tuesday September 29 and ends Saturday April 10. There are no games December 23–25, and a configurable midseason break runs February 4–7. The trade deadline is 40 days before the season ends, moved to a weekday if it falls on a weekend (March 1, 2027). Playoffs start the following week. Later regular seasons start on the last Tuesday of September and retain the same calendar structure.

The schedule generator accepts blocked date ranges from params. The holiday and midseason breaks are enabled by default. Reserve a WJC event window around December 26–January 5 with no NHL pause; E5 fills it. Reserve an Olympic break window in February, enabled only in Olympic years and off by default; E7 fills it. Neither future event should require schedule-generator code changes.

## Trades calendar
- Season 1: no trades until game 20.
- Deadline: 40 days before regular-season end, moved to a weekday if it falls on a weekend.
- After that: sparse early, spike before the deadline (buyers vs sellers by team state), draft-day trades, offseason moves.
- Total volume calibrated against real seasons.
- Trade logic lives in 09.

## Olympics
- Every 4 years. NHL pauses in February.
- Nations select best available. Fillers generated when short; they become real undrafted players who continue to exist (00).
- Group stage + knockout.
- Effects: chemistry bonus for teammates who win together (small, carries to club linemates), injuries carry back, small HoF score bonus for gold.
- Honours: gold, MVP, tournament all-star team.

## Team names (parody)
Fixed for the league's life. Mapped to real franchises for templates, markets and divisions.

| Real franchise | League name |
|---|---|
| Anaheim | Anaheim Disneys |
| Boston | Boston Tea Partiers |
| Buffalo | Buffalo Blue Cheeses |
| Calgary | Calgary Stampeding Bulls |
| Carolina | Carolina Flytraps |
| Chicago | Chicago Beans |
| Colorado | Colorado Snoops |
| Columbus | Columbus Explorers |
| Dallas | Dallas Cowboys |
| Detroit | Detroit Mechanics |
| Edmonton | Edmonton Mall Rats |
| Florida | Florida Men |
| Los Angeles | Los Angeles Paparazzi |
| Minnesota | Minnesota Nationals |
| Montreal | Montreal Blue Coats |
| Nashville | Nashville Hakaris |
| New Jersey | New Jersey Sons |
| NY Islanders | New York Fishermen |
| NY Rangers | New York Wall Streeters |
| Ottawa | Ottawa Bureaucrats |
| Philadelphia | Philadelphia Fighters |
| Pittsburgh | Pittsburgh Steelworkers |
| San Jose | San Jose Tech Bros |
| Seattle | Seattle Baristas |
| St. Louis | St. Louis Arches |
| Tampa Bay | Tampa Bay Cubanos |
| Toronto | Toronto Delays |
| Utah | Utah Stormin Mormons |
| Vancouver | Vancouver Salmon |
| Vegas | Vegas Gamblers |
| Washington | Washington Lobbyists |
| Winnipeg | Winnipeg Cleavers |

## Team markets
Each team has a metro area and home region (for player hometown affinity, 02) and a market profile:
- **Fan intensity**: market size, passion, media pressure. Mostly fixed, set from the real market.
- **Fan sentiment**: current mood, driven by results vs expectations over seasons.
Effects on FA appeal, morale and recaps are in 02.

## Flavour systems
**Captains**: chosen preseason by leadership, tenure and age. Two alternates. A team can leave the C vacant.

**Rivalries**: real rivalries seeded at moderate strength in year 1 (Battle of Alberta, Original Six pairs, Battle of Pennsylvania, etc.). Score grows with playoff meetings (more for long or close series), division games and close standings races. Slow decay.

**Jersey numbers**: players have a preferred number. Conflicts resolved by seniority. Retired numbers are unavailable.

**Retired numbers**: on retirement, if the player's career value with one team passes a threshold (tenure, awards, Cups, captaincy).
