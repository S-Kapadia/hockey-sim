# 03 Game Sim

Reads: Player, ratings and composites, traits, tendencies, Line, Chemistry, Coach, morale, injuries. Writes: Game, GoalEvent, per-game player, goalie and team stats, ThreeStars, Injury, notable performances.

## Philosophy
- NHL 27 gives player identity (granular ratings, archetypes). Hockey GM gives the structure (lines, shifts, on-ice events). Neither is copied directly.
- **Ratings only shift rates around a calibrated base rate.** Base rates control how much happens (league totals look like the NHL). Composites, chemistry and tendencies control who makes it happen. This is the fix for Hockey GM's stat drift and blurred roles.

## Output shown to the user
Final score plus scoring summary: period, time, scorer, assists, strength (EV/PP/SH/EN), and Three Stars. Everything else is stored as stats.

## Shift-segment model
Each game is split into shift segments of about 45 seconds (about 120 per game).

1. **On ice**: coach deployment picks each team's forward line and D pair (TOI targets, matchups such as shutdown line vs top line, PP and PK units, situational risk: trailing late uses high-risk units).
2. **Faceoff** after stoppages: Possession composite tilts who starts with the puck.
3. **Shot attempts**: each team's attempt rate for the segment = base rate for the state (5v5, PP, PK, 4v4, 3v3, empty net) x on-ice offense vs opponent defense composites x chemistry profile (O, D, Risk) x small effects (score effects, home ice, morale, fatigue).
4. **Resolve each attempt**:
   - Blocked, missed or on net (shooter accuracy vs opponent shot blocking).
   - Danger tier: low, medium, high (Risk pushes toward high danger at both ends).
   - Shot zone (02), then goal or save: tier base rate x shooter finishing x zone x goalie composites and per-game form (Composure).
5. **Goal**: scorer and assisters chosen from on-ice players, weighted by tendencies and composites. Clutch adds a small boost late in close games and playoffs. Plus/minus to everyone on ice.
6. **Other events per segment** (each about one extra roll): hits, takeaways, giveaways, blocked shots, faceoffs, penalties (from temperament and physical play; switch the state to PP/PK).
7. **Game state feedback**: score and clock feed back in. Score effects, empty net pulls when trailing by 1 or 2 late.
8. **Overtime**: regular season 3v3 for 5 minutes, then shootout (Breakaway composite vs shooter). Playoffs: continuous 20-minute 5v5 periods.

## In-game injuries
- An injury can happen during a segment (hazard from 04).
- The player leaves the game. The coach redistributes his minutes among the remaining players (11 F or 5 D).
- No callups or signings during a game. Replacement happens after the game through the normal fill order (09).

## Goalie usage
- Starter gets about 55 to 60 starts. Backup takes the second game of back-to-backs (real calendar, 14).
- Fatigue beyond a workload threshold (Workload composite) lowers performance.
- Tandems when the two goalies are close in quality.
- Goalie pulled for the extra attacker late when trailing.

## Lines
CPU line builder (02, chemistry) picks lines by net effect weighted by coach risk tolerance. Re-sorted about every 10 games or on injury.

## Cost estimate (Java)
- About 120 segments x roughly 10 to 20 dice rolls = a few thousand random draws per game.
- About 1,400 games per season (regular season + playoffs) = a few million draws: tens of milliseconds of compute.
- Writing results to SQLite (about 60k per-game player rows per season, batched) costs more than the sim itself, under a second.
- Calibration runs skip the DB and keep everything in memory, so many seasons run per minute across cores
  (parallel streams or an executor in the JVM). Benchmarked with JMH.

## Calibration targets
Pulled from the Reality DB (11), not hardcoded:
- Goals, shot attempts, shots, shooting % and save % per game and their spread
- PP %, share of goals on PP, EN goal rate, OT and SO rates
- Hits, blocks, takeaways, giveaways, faceoff % distributions
- Points share by position and archetype
- Scoring leader distribution (how many 100-point players, 50-goal scorers, 70-point D)
- Goalie season sv% spread

## Stats
Per-game rows store **components**. Everything else is derived at display time. Season totals are sums (00). Season and career highs are saved with season totals so they survive game log pruning.

### Skaters: stored per game
| Category | Stats |
|---|---|
| Scoring | G, primary A, secondary A, PPG, PPA, SHG, SHA, GWG, OT goals, EN goals, game-tying goals, go-ahead goals, 3rd period goals |
| Shooting | Shots on goal, missed, blocked by opponents, individual xG, goals and shots by shot type |
| Ice time | TOI total, EV, PP, SH; shifts |
| On-ice (5v5) | Shot attempts, shots, xG and goals, for and against; zone starts (O, D, N) |
| Physical and defense | Hits, hits taken, blocked shots, takeaways, giveaways |
| Faceoffs | Won and lost, by zone (O, D, N) |
| Discipline | PIM, penalties taken, penalties drawn |
| Shootout | Attempts, goals |

### Skaters: derived
Points, primary points, +/-, sh%, Corsi%, Fenwick%, xGF%, PDO, on-ice sh% and sv%, relative stats, per-60 rates, goals minus xG, IPP, zone start %, penalty differential, faceoff % by zone, assist combos (most common scorer-assister duos, from goal events).

### Goalies: stored per game
GP, GS, W, L, OTL, TOI, shots against and saves by danger tier and by zone (glove high, glove low, blocker high, blocker low, five hole), goals against, xG against, rebounds allowed, shutouts, shootout attempts and saves.

### Goalies: derived
Sv%, GAA, GSAx, high-danger sv%, sv% by zone (shows each goalie's weak spot), rebound rate, quality starts, really bad starts.

### Teams: stored per game
GF, GA, shot attempts, shots, xG for and against, PP opportunities and goals, PK, faceoffs, hits, blocks, PIM.

### Shot types
Every shot gets a type: wrist, slap, snap, one-timer, tip, backhand, rebound, rush. Weighted by the shooter's archetype and tendencies (net-front players tip, snipers one-time). Shown in the scoring summary ("one-timer from the slot").

### All-in-one value: GAR and WAR
- Goals above replacement from components: EV offense, EV defense, PP, PK, penalty differential, faceoffs; goalies via GSAx.
- Replacement level: what a roughly 50 OVR call-up produces in the same minutes.
- WAR = GAR / about 6 goals per win.
- Feeds Hart voting, HoF career score, draft re-grades and contract value. Exact formula designed later.

### Quality of competition and teammates
TOI-weighted average quality of on-ice opponents and linemates. Accumulated per segment, small storage cost. Included if it proves easy at build time (expected a few hours); otherwise a later optimization step. Main work is choosing the quality metric.

## Still to define
Base rates per state, composite-to-rate functions, danger tier rates, TOI targets, penalty rates, score effects, effect sizes (13).
