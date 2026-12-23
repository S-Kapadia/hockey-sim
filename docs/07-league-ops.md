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
- Division, conference and inter-conference game counts (verify the 84-game split).
- 42 home and 42 away per team.
- No team plays twice in a day.
- Back-to-back limits, realistic count per team per season.
- Weekday density like the real NHL: heavy Tuesday, Thursday and Saturday, light Monday and Wednesday, some Sunday matinees.
- Home stands and road trips of realistic length.
- Breaks: holiday break (Dec 24 to 26), Olympic break.

Approach: heuristic generator first (fill weeks with target daily game counts, repair constraint violations). It improves over time. Optional MIP version later (same type of model as the FIFA scheduling project).

### E2 temporary schedule and goalie rest

E2 currently uses `PlaceholderSchedule`: 84 deterministic rounds of 16 games
(1,344 total), with rounds placed two days apart. It is a runner fixture, not the
league schedule: it does not solve date density, trips, breaks, or
schedule-aware back-to-backs. E3 replaces it and wires scheduled games into
`League.advance`.

The E2 goalie-start rule is also temporary. Each goalie independently has the
configured 25% backup-start chance (`goalie_backup_start_probability=0.25`);
the engine does not receive prior game dates and therefore does not yet adjust
for the second night of a back-to-back. E3 supplies schedule/rest context, after
which the goalie-rest rule can use actual back-to-backs.

Playoff scheduling: series games every other day or so, with occasional back-to-backs, dates generated per round.

## Standings
W-L-OTL, points, last 10 games (L10), standard NHL tiebreakers (regulation wins, then regulation + OT wins, then goal differential). No streak tracking.

## Trades calendar
- Season 1: no trades until game 20.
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
