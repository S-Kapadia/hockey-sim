# 10 History and Narrative

Reads: stats, results, transactions, injuries, projections. Writes: Award, Honour, HallOfFame, records, Recap, Projection.

## Preseason projections
Projected points per team. Used by Jack Adams, GM of the Year, coach firing and recaps.

## Awards

### Stat awards (formula)
Art Ross, Rocket Richard, Jennings, Presidents' Trophy, conference champions (Prince of Wales, Clarence Campbell).

### Voted awards (simulated voters)
Mechanics:
- About 190 simulated voters.
- Each voter scores candidates: weighted features + personal noise + bounded biases.
- Each voter ranks a top 5. Ballots scored 10-7-5-3-1.
- Output: finalists, winner, vote points, first-place votes.
- Biases are capped parameters. Voter weights drift slowly with a mean-reverting random walk inside a small band, so eras feel slightly different without anything weird.
- Weights fitted against real voting tables (11).

| Award | Main features | Bias |
|---|---|---|
| Hart | Points, team success, value to team | Goalies penalized but can win |
| Ted Lindsay | Skill and production | Less narrative |
| Norris | Points, TOI, defensive impact | Slight offensive tilt only |
| Vezina | GSAx, wins, sv%, minimum workload | None |
| Calder | Rookie production, real eligibility rules, D and G adjusted | Points-heavy |
| Selke | Defensive impact, faceoffs, some points | Slight reputation inertia, capped |
| Lady Byng | Low PIM + strong production | None |
| Masterton | Strong return after missing significant time | None |
| Jack Adams | Team result vs projection | None |
| Conn Smythe | Playoff performance | Strong lean to Cup winner |
| GM of the Year | Roster improvement vs last season and projection | None |
| King Clancy | Leadership trait, tenure | None |
| Messier Leadership | Leadership trait, captaincy, team success | None |

## Honours
- All-Star selections: rosters named mid-season as an honour (no simmed game). Count toward HoF score.
- All-NHL First Team and Second Team (C, LW, RW, D, D, G)
- All-Rookie Team
- Olympic gold, WJC gold
- Tournament MVP and all-star teams (Olympics, WJC)
- Best prospect per development league
- Three Stars per game

## Hall of Fame
- Checked at retirement, inducted immediately if over the threshold.
- Career score: production, peak seasons, awards, finalist appearances and vote shares, Cups, international gold.
- Year 1 veterans carry **legacy points** for their pre-league careers (estimated from age and quality), since league history starts blank (01).

## League history
Per-season summary materialized at season end: champion and finalist, award winners and voting, standings, stat leaders, notable events (records, deaths of legends, big trades).

## Team history
- Season-by-season results, playoff runs, Cups.
- Franchise leaders in basic and advanced stats (career with the team).
- Franchise records.
- Retired numbers (07).
- **Team Hall of Fame**: players and coaches, chosen on contribution to that franchise (tenure, awards, Cups, captaincy, franchise leaders). Separate from the league HoF.

## Deaths
Retired people (players, coaches, GMs) can die of old age per real life tables, never while active. Recaps and league history note the passing of notable figures.

## News feed
- Running feed of signings, trades, injuries, callups, records, retirements, deaths of legends.
- Kept in full for the current season. At the start of each new season, everything is pruned except items flagged as **headlines** (major events), which stay forever.

## Notable performances
- Not full games: a lightweight log row per notable individual performance (player, date, opponent, stat line, type).
- Triggers (starting thresholds, tunable): 3+ goals (hat trick), 3+ points, shutouts, 40+ save games, plus milestone moments (first NHL goal, 500th goal, 1000th point).
- Kept forever.

## Power rankings
Weekly, formula-based (points %, goal differential, xGF%, last 10 games). Arrows show movement vs last week. Weekly history pruned at season end; the final ranking is kept.

## Derived views (computed on the fly, no extra storage)
- **Career timeline**: draft, callup, trades, signings, awards, peak season, retirement, death. Built from drafts, transactions, snapshots, awards and season stats.
- **Draft re-grades**: each draft class re-ranked by career value. Uses the same career value score as the HoF. Compared with draft position and draft-day projection to show best picks and biggest busts.
- **On this day**: games, transactions, awards and notable performances on today's month and day in past seasons.

## Records
League, franchise, single season, career, and game highs. Milestones are not stored, they are derived from stats.

## Season recaps
1. **Storyline detector** extracts facts: award races, breakouts, collapses, Cup run, records, career-ending injuries, coach and GM firings, rookie phenoms, late bloomers and busts, robbed finalists, big trades, rivalry series.
2. **Writer** turns facts into prose:
   - Templates by default (fast for multi-season sims).
   - LLM on demand when a season is opened. Writes only from extracted facts, so no invented stats.
Recaps for: regular season, playoffs, WJC, Olympics.
