# 00 Data Model and Schema Design

The shared contract between all systems, at the design level (no SQL yet). One SQLite file per league.

## Conventions
- Integer ids. Ratings on a 0 to 100 scale.
- All randomness comes from the league seed, one RNG stream per (subsystem, season) (14).
- Every stat row carries `season`, `team_id` and `league` (NHL, JR, NCAA, EUR, AHL, WJC, OLY).
- The league stores its **params version**, so a save knows which fitted and tuned values built it.

## Table groups
| Group | Tables | Notes |
|---|---|---|
| League | league, seasons, league_history | league_history: per-season summary (champion, finalists, award winners, standings, leaders, notable events). Materialized at season end |
| Teams | teams, team_seasons, team_markets, team_history, team_hall_of_fame, retired_numbers | Identity fixed for the league's life. team_seasons: standings, projection, state, fan sentiment. Team history: season-by-season results, franchise leaders (basic and advanced), records |
| People | players, coaches, gms | Coaches link to the player they were. All people have birth date; death date and age at death once deceased |
| Player snapshots | skater_ratings, goalie_ratings, player_archetypes, player_tendencies, player_traits | One row per player per snapshot (preseason, January) |
| Player state | player_status, morale, ceilings, projections | Ceilings hidden until retirement. Projection history incl. draft-day value |
| Rosters | contracts, prospect_pool, lines, chemistry, captaincy, injuries | Chemistry stores familiarity + memory per pair |
| Games | games, goal_events, player_game_stats, goalie_game_stats, team_game_stats, three_stars | Date, weekday, slot, type. Goal times. Key stat breakdowns per game |
| Stats | player_season_stats, team_season_stats | Season totals incl. advanced components; written at checkpoints |
| Transactions | transactions | One log: trades, signings, callups, releases, IR moves, firings, retirements, deaths |
| Draft | draft_picks, pick_history, draft_classes, lottery_results | pick_history: every trade of a pick (from, to, date, protection), so a drafted player shows the pick's path |
| History | awards, award_votes, honours, hall_of_fame, records, rivalries | Records materialized at season end |
| International | tournaments, national_rosters | |
| Narrative | recaps, storylines, news_feed, notable_performances, power_rankings | News pruned each season except headlines. Notable performances kept forever. Power rankings weekly, final kept |
| Money | player_earnings | Money paid per player per season |

Standings rows in team_seasons include L10. Career timeline, draft re-grades and "on this day" are computed on the fly (10).

## Key choices
1. **Snapshots, not overwrites**: ratings, archetype blend, tendencies and changing traits get a new row at each snapshot point. History and drift come free.
2. **Composites and OVR stored in snapshots**: computed by the engine; old seasons keep the OVR they actually had.
3. **Wide rating tables**: one column per rating, split skater and goalie.
4. **Chemistry stores familiarity only**: the fit profile is recomputed from ratings.
5. **Stats**: per-game rows store the components (goals, assists, shots, TOI by state, on-ice shots and xG for and against, etc.). Season totals are sums written at checkpoints. Ratios (sh%, xGF%, PDO, GSAx, per-60s) are computed at display time. Career = sum of seasons.
6. **Records materialized** at season end.
7. **Morale**: current value + reasons on the player; monthly history for charts, deleted at the end of each season.
8. **Team identity fixed**: no rebrands.

## Game log retention
- Full game detail (goal events, per-game player and goalie stats) kept for the **current and previous season**.
- Older games keep only a minimal result row (date, teams, score, OT/SO) forever.
- Full detail kept forever for exceptions:
  - Every Stanley Cup Final game.
  - Notable playoff games: historic comebacks, thrillers (multi-OT, high scoring, late winners).
  - WJC and Olympic medal games only.
- Season stats are already stored as totals, so pruning loses nothing on player pages.

## Generated players
- International fillers (brownshirts) and emergency goalies become **real players**: listed as undrafted (UDFA), given a plausible draft year from when they were 18 or 19, and they continue to exist (can sign as FAs, play again).

## People lifecycle: death
- Players, coaches and GMs can die only after fully retiring from all hockey roles. No deaths while active.
- Mortality from real life tables by age.
- Stored: birth date, death date, age at death. Logged in transactions and mentioned in recaps.
- HoF, retired numbers and records persist.
