# 09 Front Office AI

Every team decision is automated until the user GM exists. Reads: almost everything. Writes: Transaction, Contract, ProspectPoolEntry, Line deployment rule, Coach hire/fire, GM.

## GM entity
- All GMs use the same consensus valuation. **The head coach's style drives what the team looks for** (08), keeping team building consistent; front offices come and go.
- GM personality only covers:
  - Aggressiveness: how often he trades and how big a gain he needs.
  - Patience: tolerance for losing, coach firing threshold, rebuild length.
  - Loyalty: keeps his own players, re-signs vets.
- GMs get fired when results lag. A new GM changes aggressiveness and patience, and may hire a new coach, which changes the team's style.

## Roster composition and injury backups
- 23-man roster: about 14 F, 8 D, 2 to 3 G. The extras are scratches who cover injuries.
- Injured players go on IR or LTIR to free roster spots (06).
- Injury fill order: healthy scratches first, then an emergency FA signing (06).
- Pool callups only happen in the preseason and January windows (05), never as an injury fix in between. A team hit hard by injuries can use the January window.
- Always carry at least 2 healthy goalies; emergency goalie signing if needed (06).

## Team state
Contend, bubble or rebuild. Derived from roster strength, core age, cap situation and recent results. Re-evaluated preseason and at the deadline.

## Decisions
| Decision | Logic |
|---|---|
| Prospect callups | Rule in 05 |
| Deployment | Rebuild gives young players more minutes, contend leans on vets |
| Draft | Consensus projected potential plus small positional and coach-style need |
| Re-signing | Value model vs cap space and fit |
| Free agency | Budget from cap space and needs, offers from value model plus personality |
| Trades | See below |
| Buyouts | Bad contract + cap pressure |
| Coach | Fire on underperformance vs patience, hire best available fit |

## Trade logic
Trades happen because teams value assets differently from their own situation. A trade goes through when both sides see a gain above their threshold.

### Asset value (shared consensus, no GM disagreement)
| Asset | Value comes from |
|---|---|
| Player | Current OVR and role, projected trajectory (age, projected potential), contract surplus (value vs cap hit over remaining term, % of cap), injuries, trade request (small discount) |
| Prospect | Projected potential, age, pool time remaining |
| Draft pick | Draft value curve at the expected slot (original team's projection), discounted for years out, adjusted for protection |

### Team perspective (what makes values differ)
- **Time preference**: contenders weight this season; rebuilders weight the future. Main engine of trades.
- **Needs**: positional and archetype gaps raise value; surpluses lower it.
- **Coach system fit**: archetypes that fit the coach's system are worth more to that team (08).
- **Cap space**: tight teams value cheap contracts more.
- **Aggressiveness**: sets how big a gain the GM needs before accepting and how often he deals.

### Deal construction
1. Sellers list available assets (rebuilders' vets, capped teams' salary, trade-request players).
2. Buyers list needs (contenders at the deadline, injured teams, teams with cap space).
3. Engine searches packages: 1-for-1, 2-for-1, player + pick, pick swaps.
4. Both sides evaluate; deal happens if both gain above threshold.
5. Constraints: cap compliance after the trade, 23-man roster, contract limit, pool limit 30, no-trade clauses.

### Rules
- Two-team trades only.
- No retained salary.
- **Pick protection** is the only conditional: a protected pick that lands in its protected range is kept by the original team and conveys the next year unprotected.
- Trade volume calibrated to real NHL seasons. Calendar in 07.

### Trade types that emerge
Deadline rentals, cap dumps with sweeteners, hockey trades (surplus for need), draft-day moves, trade-request resolutions.

### After a trade
- Short morale dip for the traded player; chemistry familiarity starts at zero.
- News headline.
- Shown in every involved player's transaction history. Draft picks keep their full trade history ("acquired from X on date"); a player drafted with a traded pick shows the pick's path.
- **Trade retro-grades**: years later, judged by WAR each side received. Computed on the fly.

### Later hook
GM Trade Wars LLM GMs could replace this logic once user GMs exist.

## Awards
GM of the Year (10): roster improvement vs last season and vs projection.
