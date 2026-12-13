# 06 Contracts, Cap and Free Agency

Reads: ratings, stats, traits, morale, awards, contract value model (11). Writes: Contract, Transaction, Season cap values.

## Cap
- Upper limit and floor per season.
- Cap grows each season by a configured rate plus noise.
- LTIR: injured players' cap hits can be exceeded while they are out.

## Contract rules
- ELCs for young signings (length by signing age, max AAV).
- RFA until UFA at age 27 or 7 accrued seasons.
- Max AAV: 20% of the cap.
- Max term: 8 years re-signing with own team, 7 years in FA (new CBA, verify).
- No-trade clauses: rare, teams are reluctant to give them. A single full NTC only: no partial lists, no separate NMC, and it can never be waived. A player with an NTC cannot be traded for the contract's term. (Trades still to be discussed in depth.)
- Arbitration (simplified): unsigned RFAs get a contract set by the value model.
- No qualifying offers: a team either re-signs its RFA (value model, arbitration fallback) or lets him become a UFA.
- Prospect pool players are unsigned while in the pool: no cap hit. They sign their ELC at callup.
- Limits: 23-man NHL roster; pool hard limit of 30; 50-contract limit counting NHL roster + AHL-stage pool players (to test) (05).
- Buyouts (simplified): the team keeps the full cap hit for the remaining term. The player goes to FA.
- No offer sheets for now.

## Contract value model
- Goal: replicate real NHL contract behaviour.
- AAV modelled as **% of the cap**, not raw dollars, so contracts scale as the cap rises.
- Inputs: recent production, ratings, age, position, awards, RFA vs UFA status. Fitted on real contracts (11), weighting recent signings.
- Market inflation is real (2026: record AAVs such as Carlsson's $18M offer sheet and Makar's $20.4M); recent-signing weighting captures it. A dynamic market factor is under discussion.
- Teams pay a little more for players who fit their coach's style (08). No GM-specific valuation biases.

## Year 1 contracts
- Each player gets a backdated deal: random signing season within his term, AAV priced on what he was worth then. Bad contracts emerge naturally.
- Young players on ELCs. Some RFA bridge deals.
- Each team's total cap hit scaled to match its real counterpart.

## Career earnings
Money actually paid each season is stored per player (including buyout payments). Career earnings are the sum. Enables "best and worst contracts in history" lists.

## Re-signing
Extension window before expiry. Willingness depends on morale, loyalty, role and team success.

## Free agency
Each offer gets a utility score. The player picks the best with some noise.

| Factor | Notes |
|---|---|
| Money | AAV and term |
| Contender status | Weighted more for older players |
| Role | Projected line, PP time, starter vs backup |
| Hometown | Small bias |
| Draft team loyalty | Scaled by loyalty trait |
| Chemistry | Former linemate on roster |
| Coach | Past coach or fitting system |

Traits set the weights (greed raises money weight, loyalty raises current team weight).

Timing:
- Day-1 wave for top players.
- **Asking price decay**: the longer a player goes unsigned, the lower his ask (AAV and term). Decay per week, faster for older and lower-rated players, slower for greedy players. Floored at the league minimum.
- Unsigned players keep signing into the season at reduced asks.
- **The FA pool stays alive all season**: unsigned vets, released players and undrafted players remain available as depth. No preseason cutoff, no Europe destination.
- Unsigned players only decide on retirement at the offseason Retirements phase (04). Each season spent unsigned sharply raises the chance they retire.

## Emergency signings
- League minimum, rest-of-season or 1-year deals.
- Used when healthy scratches cannot cover injuries (fill order in 09).
- Realistic mid-season comeback signings for aging vets.
- Goalie emergency: if a team is down to one healthy goalie, it signs an FA goalie. If the pool has none, it signs a generated replacement-level emergency goalie (like international brownshirts).

## Injured reserve
- **IR**: a player out for an extended period frees his roster spot. His cap hit still counts.
- **LTIR**: long-term injuries also give cap relief (see Cap).

## Waivers
None. Released players go straight to FA.
