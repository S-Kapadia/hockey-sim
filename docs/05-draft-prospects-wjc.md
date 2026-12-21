# 05 Draft, Prospects and World Juniors

Reads: player model (02), development (04), draft value curve and NHLe (11). Writes: Player (prospects), DraftPick, ProspectPoolEntry, InternationalTournament, Honour.

## Real-world reference
- Draft age: almost always 18, some overage picks at 19 or 20.
- Average NHL debut: about 21 to 22.
- Elite first-rounders: 18 to 19. Junior: 21 to 22 (junior until 20, then AHL). NCAA: 21 to 23. Europe: 20 to 24. Goalies: 23 to 25.
- On our OVR scale, by draft slot:

| Draft slot | OVR at 18 | Projected potential | Typical NHL arrival |
|---|---|---|---|
| Generational top pick (rare) | 68 to 78, skips the pool | 92 to 99 | 18 |
| Top 3 | 55 to 65 | 85 to 95 | 18 to 19 |
| Rest of top 10 | 46 to 55 | 78 to 88 | 19 to 20 |
| Late 1st | 40 to 48 | 70 to 80 | 20 to 22 |
| Round 2 | 35 to 43 | 62 to 72 | 21 to 23 |
| Rounds 3 to 5 | 30 to 38 | 55 to 66 | 22 to 24, most never |
| Rounds 6 to 7 | 25 to 32 | 48 to 58 | 23 to 25, rare |

Shape anchored on the 2019 class: round 1 mostly became NHL players with a few busts; round 2 about a third reached 200+ GP; rounds 3 to 7 mostly never played, with rare steals. The D2 draft value curve fit (several classes, about 2010 to 2018) replaces these as calibration targets, including the share of each round reaching 200 GP.

Development pace is roughly the same for everyone (about 4 to 6 OVR a year from 18 to 22). Rounds differ by starting point and ceilings, not by separate rules.

Projected potential in the table is the league's consensus estimate, not the true ceiling. True ceilings are hidden and drawn from fat-tailed distributions around it, wider in later rounds, so a round 5 pick projected at 60 can occasionally have a true ceiling of 85+ (franchise steals like Kucherov, Point, Kaprizov) and a top-3 pick can bust.

Goalies start relatively lower and arrive later (23 to 25); goalie floor is 30.
- Skater floor is 25: nothing is generated below it, including raw late-round picks (see 02).

## Draft class generation
- New class each year, large enough for 7 rounds x 32 plus undrafted.
- Mostly 18-year-olds, some overage 19 and 20.
- Draft eligibility is age 18 by September 15. Starting class age mix is about
  85% age 18, 12% age 19 and 3% age 20.
- Each prospect gets a development league (JR, NCAA, EUR), current ratings, hidden group ceilings from fat-tailed distributions, bloom timing and work ethic.

Hidden ceilings are centred on projected potential. In round 1, the top three
have a median near 90, about 80% reach 80+, and about 5–10% bust below 75;
picks 4–10 and the late first sit slightly below projection. Rounds 2–7 have
medians about 2–4 points below projection. For rounds 3–7, starting tail targets
are about 9% at 70+, 3% at 80+, 1.5% at 85+ and 0.5% at 90+. The upper tail
thins smoothly without a pile-up just below the cap; a 99 ceiling appears in
roughly 30% of seeds (about one per 13 draft classes). Undrafted prospects use
the round 6–7 distribution; their current ceiling tail is too fat and remains
an open tuning item. Goalie prospects number 2–5 per team. Adult free agents
(age 23+) have a floor of 40 OVR for skaters and 45 for goalies. These
quantities are starting targets for calibration.

Generated names must not match any Reality DB player from any season. Names
use per-country Faker pools with masculine surname forms, hockey-style Russian
transliteration without apostrophes, modern first names, and about 30%
French-Canadian names for Canada. Preserve Mc/Mac and O' casing, reject a first
name that equals its surname, and prevent duplicate full names within a league.

## Projected potential
- Every young player has a visible **Projected Potential**: the league's consensus estimate of his future OVR. True ceilings stay hidden.
- Built from current ability, age, league stats and ceilings, plus noise. Noise is larger for EUR prospects (less visibility) and shrinks as the player ages and plays.
- Updated every season from observed performance and development, so a prospect's stock rises and falls.
- Teams draft from the consensus projection plus small noise, adjusted for positional and coach-style need. No GM-specific biases.
- The projection **at draft time is stored**, so history can label players: bust (peak far below draft projection) or steal (peak far above). Shown on the draft history page.
- **Projection converges with age**: projected potential = a blend of current ability and the estimated ceiling, with the ceiling's weight shrinking each year. Each season the ceiling estimate is updated from how fast the player actually developed vs expectation. By about 25 to 26 the projection is mostly current ability. A 25-year-old former first overall pick who never developed sees his projection, and trade value, fall toward what he is now. Draft pedigree fades; a small late-bloomer chance remains.

## Boom and bust
Steals and busts emerge from several sources, not one bust roll:
1. **Overestimated**: draft projection too high, true ceilings never that good.
2. **Early bloomer**: dominant at 18 from early maturity, then flattens (Yakupov).
3. **Low work ethic**: talent without growth.
4. **Mismanaged**: rushed into an overmatched role or buried, development stalls (Shane Wright-style slow start). Can recover later with real minutes if ceilings are real.
5. **Injuries**: serious early injury, never the same.

Steals: underestimated (often EUR), late bloomers, high work ethic.
- First round: higher mean ceilings, tighter spread.
- Later rounds: low mean, wide spread, more late bloomers (Aho, Kaprizov).
- Calibrated against real P(NHL regular) and P(star) by pick, including the share of stars drafted outside round 1.

## Draft order
- Non-playoff teams go through the lottery (current NHL rules, verify).
- Playoff teams ordered by results.
- Teams pick by projected potential plus a small positional and coach-style need adjustment (09).

## Prospect pool
- Drafted players enter their team's pool, unless they skip it.
- **Elite picks can skip the pool**: if a draftee already fits a real NHL role (see level fit in 04), he goes straight to the NHL.
- **Two callup windows per season**:
  1. **Preseason**: the main decision.
  2. **January**: runs right **after** the mid-season rating tick (04), so decisions use the updated ratings. A second chance for prospects who tore up their league or teams hit by injuries.
- Prospects stay in their development league all season unless called up in a window. No callups outside the windows, including for injuries (09).
- **Max seasons in pool**: 4 for skaters (all paths), 6 for goalies (config values). At expiry: call up or release to FA.
- **Callups are permanent.** No sending down. Callups count against the cap and roster limit.
- **Pool hard limit: 30 prospects per team.** Over the limit, the team must release prospects (they enter FA) or trade them.
- **Contract limit (to test in calibration)**: NHL-style 50-contract limit per team. NHL roster + AHL-stage pool players count; JR, NCAA and EUR pool players do not (they would be unsigned in real life).
- Pool players develop at their league's rate (with level fit) and produce stat lines via inverse NHLe.
- **AHL step**: junior pool players move to the AHL development league at age 20 (mirrors the real rule that junior players can't join the AHL before 20). NCAA and EUR players can move to the AHL when they leave school or their club.
- Undrafted players enter FA. Late bloomers can be signed later.

### Callup rule (until user GM exists)
Call up (or skip the pool at the draft) if any:
- He would get **real minutes** in his projected role, not scratches.
- He is **dominating** his current league and stagnating.
- His pool time is expiring and he is above replacement level.

Rebuilding teams call up earlier because they will give minutes. Contenders wait.

## World Juniors
- Annual.
- Eligibility: under 23 and fewer than 25 career NHL games (custom rule, real tournament is U20).
- National rosters: best available by position. Countries without enough players get generated replacement-level fillers. They become real undrafted players with a plausible draft year and continue to exist (00).
- Format: group stage + knockout.
- Effects: strong performances raise projected potential and add a small development feedback bonus.
- Honours: gold medal, tournament MVP, tournament all-star team.

## Prospect awards
Best prospect per development league each season (JR, NCAA, EUR, AHL).
