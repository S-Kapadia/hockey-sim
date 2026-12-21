# 02 Player Model

Reads: Reality DB outputs (11). Writes: Player, ratings, tendencies, traits.

## Layers of a player
1. **Identity**: name, nationality, birth date, size, handedness, position (primary + secondary).
2. **Role**: archetype blend.
3. **Ability**: granular ratings, rolled up into composites.
4. **Style**: tendencies.
5. **Personality**: traits (intangibles) and morale.
6. **Trajectory**: ceilings (per rating group), bloom timing, and the visible projected potential.

## Core idea
- Position, archetype and ratings are separate.
- **Archetype** is a prior: a correlated distribution over ratings, tendencies and size. Players are **blends** (a Boldy type might be 0.6 Elite Two-Way + 0.4 Sniper).
- **Archetype is style, not quality.** A Dynamic Playmaker can be a 58 OVR depth player.
- **Granular ratings** give identity and drive development. They roll up into a small set of **composites**, and only composites drive the sim (03). Calibration happens on composites and outputs.
- Real data has no "agility" number, so archetype rating profiles are hand-designed from real NHL play, then tuned by calibration. Shape profiles are in 02a.
- Archetypes do not decide lines. Lines come from OVR and composites. Archetype only nudges role details (a Matchup Forward gets more defensive-zone starts).

## OVR
- **OVR measures value to a team**, not offensive skill. A Lowry-type shutdown center can rate as highly as a sniper. Role composites show *how* a player provides value.
- Composites are built the same way for every player (a shot is a shot). OVR weights the composites **by position**: D weights suppression and transition more, C weights possession more, wingers weight finishing and shot generation more. Weights are tuned.

### Skater tiers
Tier is **quality**, not role. Where a player actually plays (1st line vs 3rd,
top pair vs 3rd pair) comes from the line builder (coach deployment, chemistry,
roster needs), not from the tier table directly — a Top-line-tier player can be
buried on a stacked roster, and a Middle-six player can play top-6 minutes on a
thin one.

| OVR | Tier | Typical role (F / D) |
|---|---|---|
| 97+ | Generational | Position-defining franchise player |
| 90 to 96 | Elite | MVP and All-NHL level |
| 80 to 89 | Star | First line / top pair, All-Star (wide band: 89 near-elite, 80 low-end) |
| 72 to 79 | Top-line | Top-6 forward / top-4 D |
| 64 to 71 | Middle-six | 2nd or 3rd line / 2nd pair |
| 55 to 63 | Depth | 3rd or 4th line / 3rd pair |
| 50 to 54 | Fringe | Fringe NHL, frequent scratch |
| 45 to 49 | Tweener | AHL call-up level |
| 25 to 44 | AHL and junior | Development, depth free agents |

Defencemen use the same OVR bands with D labels: Top-line shows as Top-four,
Middle-six as Second pair, Depth as Third pair. Generational, Elite, Star,
Fringe, Tweener and AHL keep their names. Labels are display only; the engine
uses one skater tier set.

The skater scale floor is 25: nothing is generated below it, including raw 18-year-old late-round picks. Draft-age targets by slot are in 05.

Calibration target: the count of players in each tier per season should look like
the real NHL. Tier is quality, not role: counts say how many players of that
quality exist league-wide, and the line builder decides where they play.
Anchored on an average team (about 7 of its 10 top-6 F / top-4 D roles filled by
genuine top-line-or-better players, the rest by middle-six players playing up).
Year 1 skater shares per team (league total at about 735 skaters): Generational
1 to 2 league-wide, Elite about 0.85 (26 to 28), Star about 1.5 (45 to 50),
Top-line about 4.7 (about 150), Middle-six about 5.6 (about 180), Depth about
5.6 (about 180), Fringe about 1.7 (about 55), Tweener about 1.1 (about 35), AHL
and junior the remainder (about 56). Depth and above is about 585, matching the
576 skaters dressed each night. Apply as shares, since the skater total changes
when templates are regenerated. Numbers to be checked against the generated
league.

Evidence floor: Elite and Generational require 120+ games played across the
multi-season window; below that, cap at Star (overrides are exempt). A hot
small sample shouldn't be enough to claim a top-two tier on its own.

Within a tier, OVR follows rank: the best player in a tier sits at its top, the
last at its bottom. Year 1 slot targets come from rank within tier plus small
jitter (about ±2), never jumping into the Generational tier.

Year 1 tier overrides are authored in `params/authored/tier_overrides.toml`.
An override may name any tier and optionally a rank within it (`top`, `middle`,
or `bottom`). Current anchors are McDavid, Hagel and Kucherov as Generational;
MacKinnon, Makar and Quinn Hughes at the top of Elite; and Crosby and Bedard at
the bottom of Star. Goalies with 60 or more games in the window cannot fall
below Backup. These are starting values and may change with calibration.

### Goalie tiers
Same quality-vs-role split as skaters: **starter/backup is a depth-chart role,
not a tier.** A 78 OVR goalie behind an 89 is a backup by role; the same 78 on a
weak team with no competition starts 60 games. Tier says how good he is, not how
many starts he gets.

| OVR | Tier | Typical role |
|---|---|---|
| 95+ | Generational | Franchise starter, Hart-level seasons possible |
| 90 to 94 | Elite | Vezina contender |
| 84 to 89 | Star | Top starter, All-Star level |
| 77 to 83 | Established No. 1 | Clear starter, 55 to 60 starts |
| 70 to 76 | Tandem / average starter | Starter on weaker teams, 1A/1B elsewhere |
| 63 to 69 | Quality backup | 25 to 30 starts, can carry a stretch |
| 56 to 62 | Backup | Spot starts, back-to-backs |
| 50 to 55 | Fringe NHL / AHL starter | Third goalie, emergency call-up |
| 30 to 49 | AHL and junior depth | Development |

The goalie scale floor is 30.

Year 1 goalie counts: Generational 0, Elite 3 to 5, Star 6 to 8, Established No.
1 10 to 12, Tandem about 20, Quality backup about 15, Backup about 10.

Evidence floor: Star and Elite require 60+ games played across the
multi-season window; below that, cap at Established No. 1 (overrides are
exempt).

### Goalie volatility vs sustained greatness
- **Season results = true talent (OVR) + season noise.** Volatility from year to
  year is noise layered on a stable talent level, not the talent itself jumping
  around.
- **Noise shrinks with Consistency and Composure.** Elite and generational
  goalies skew toward high consistency, so they stay elite for years (the Hasek
  case) with occasional off seasons rather than wild swings.
- **Middle-tier goalies swing the most year to year** — lower consistency, and a
  single bad bounce (or hot streak) moves their season numbers more.
- True talent still follows the goalie aging curve (late peak, decline after 33)
  independent of this season-to-season noise.

## Archetypes

### Hybrids
- **Blends**: every player has a dominant archetype plus secondary weights. Most players carry a meaningful secondary (roughly 25%+). Pure archetypes are the minority.
- **Position hybrids**: secondary positions with familiarity. Archetypes common at both C and W produce natural C/W swing players.

### Forwards (one shared pool, per-position frequencies)
C and W draw from the same archetype definitions. Each position has its own distribution (dominant archetype share, sums to 100). Rough starting values, to be fit from clustering real NHL forwards (11).

| Archetype | Identity | C example | W example | C % | W % |
|---|---|---|---|---|---|
| Dynamic Playmaker | Speed and vision drive everything | McDavid, Jack Hughes | Kaprizov | 8 | 8 |
| Cerebral Playmaker | Pass-first, wins with IQ not speed, ages well | Robert Thomas, Backstrom | Kucherov, Panarin, Marner | 16.5 | 10 |
| Sniper | Elite shot, shoot-first | Matthews, Tage Thompson | Pastrnak, Caufield | 4 | 11 |
| Power Forward | Skill plus physicality, wins battles | J.T. Miller, Sam Bennett | Matthew Tkachuk, Tom Wilson | 10 | 14 |
| Elite Two-Way | Real offense plus elite defense | Barkov, Bergeron, Kopitar | Mark Stone, Boldy | 10 | 8 |
| Matchup Forward | Defense-first vs top lines, PK, key draws, modest offense | Danault, Lowry, Staal, Cirelli | Lehkonen types | 18 | 9 |
| Net-Front Grinder | Tips, rebounds, dirty goals | Rare | Hyman | 3 | 11 |
| Grinder | 4th line, forecheck, PK, little offense | Nic Dowd | Heavy 4th-line wingers | 15 | 12.5 |
| Speed Checker | Fast forechecker, PK speed | Yanni Gourde | Fast PK wingers | 10 | 11 |
| Agitator | Gets under skin, draws penalties, hits | Sam Bennett (blend) | Marchand (early career) | 5 | 5 |
| Enforcer | Fights, protects teammates, very rare in the modern game -- real data shows about 0%; the label requires real fighting majors, not just a physical/low-skill profile (11) | Very rare | Ryan Reaves (late career) | 0.5 | 0.5 |

Blend examples: MacKinnon = Dynamic + Power + Sniper. Draisaitl = Sniper + Cerebral + Power. Prime Bergeron = Elite Two-Way, drifting toward Matchup with age.

### Defence
| Archetype | Identity | Activation | Size | Usage | Examples | D % |
|---|---|---|---|---|---|---|
| Offensive Rover | Carries the puck, joins every rush | Very high | Small to average | Top pair, PP1 QB | Makar, Quinn Hughes | 8 |
| Puck-Mover | Clean exits and first passes | Medium | Average | Top 4, PP2 | Morrissey, Devon Toews, Theodore | 20 |
| Point Shooter | Bomb from the point, PP trigger man | Medium | Average to big | Top 4, PP1 shooter | Bouchard, Rasmus Andersson, prime Weber | 10 |
| Two-Way D | Plays every situation | Medium | Average to big | Top pair, PP and PK | Hedman, Dahlin, Josi | 20 |
| Shutdown D | Positional and stick defender, kills rushes | Low | Average to big | Top 4 vs top lines, PK1 | Slavin, Hampus Lindholm | 22 |
| Physical Stay-at-Home | Hits, blocks, clears the crease | Very low | Big | 3rd pair, PK | Trouba, Chiarot, Tanev | 20 |

D/F swing players (Burns) are handled by the very rare secondary position, not an archetype.

Shares v2: partial move toward real data where v1 (per-60) and v2 (composition) clustering agreed;
authored where they disagreed or style isn't observable. See docs/reports/d2d-archetypes-v2.md.

Real-player archetypes use authored scoring recipes in
`params/authored/archetype_recipes.toml`, replacing the v1/v2 clustering
assignment. Recipes score multi-season weighted style features: goals share,
primary-assist share, shot share, hits, blocks, takeaways, giveaways, PK share,
and defensive-zone share. Features are z-scored within position and
unit-normalized; optional biases include −0.6 for Offensive Rover and −0.3 for
Dynamic Playmaker. O-zone and PP deployment shares are excluded because they
track player quality. Net-Front Grinder requires physical play. The blend is a
temperature-softened top two: the median dominant share is about 0.70 and pure
blends are at most about 20%. Famous-player corrections belong in
`params/authored/archetype_overrides.toml` (Matthews, Pastrnak, Marchand, Tom
Wilson, Barkov and Makar). Goalies are assigned to match the 35/20/45 shares
above, with a small height tilt. Players with too little data sample from
their position's shares. These values are starting points.

### Goalies
| Archetype | Identity | Depth | Variance | Size | Examples | G % |
|---|---|---|---|---|---|---|
| Positional | Square, calm, rarely out of position | Medium | Low | Big | Hellebuyck, Andersen | 35 |
| Athletic | Reflexes, scrambles, highlight saves | High | High | Small to average | Saros, prime Quick | 20 |
| Hybrid | Big frame with athletic movement | Medium | Medium | Big | Vasilevskiy, Shesterkin | 45 |

Puck-handling goalies and battler/scrambler types come from tendencies, ratings and traits, not separate archetypes.

### Archetype drift and Adaptability
- Each offseason, compute how well the player's current ratings fit each archetype profile. That gives a target blend.
- The actual blend moves toward the target at a rate set by the **Adaptability** trait.
- **High adaptability**: an aging dynamic scorer transitions into a Two-Way or Matchup role (the Jordan Staal path) and keeps his value.
- **Low adaptability**: he keeps playing his old style. His tendencies don't change, so a speed player who loses speed keeps trying rushes with worse outcomes and becomes irrelevant faster.

## Positions
- Primary and secondary position, each with a familiarity value. Playing the secondary costs a little effectiveness.
- C to wing: common. Wing to C: common (faceoffs limit it).
- Forward to D or D to forward: very rare (prime Brent Burns rare).
- Wingers play either side. Off-wing assignment happens naturally based on handedness and lineup needs.

## Size
- Height and weight are sampled jointly with ratings inside each archetype distribution.
- Bigger players: higher strength, body checking, shot blocking, reach (stick checking, net-front); slightly lower agility and acceleration.
- Goalie size feeds Perimeter Saving.
- Weight rises through the early 20s as players fill out, nudging strength up.

## Skater ratings (24)
Inspired by NHL 27's categories, adapted for a sim.

| Group | Ratings |
|---|---|
| Skating | Top Speed, Acceleration, Agility, Balance, Stamina |
| Puck Skills | Stickhandling, Puck Protection, Hand-Eye (tips, one-timers, rebounds) |
| Playmaking | Passing Accuracy, Vision |
| Shooting | Wrist Shot Accuracy, Release, Slap Shot Power, Slap Shot Accuracy |
| Hockey Sense | Offensive Awareness, Defensive Positioning, Poise |
| Defending | Stick Checking, Shot Blocking, Gap Control |
| Physical | Strength, Body Checking, Fighting |
| Specialist | Faceoffs |

## Skater composites (what the sim uses)
| Composite | Built from | Drives |
|---|---|---|
| Transition | Speed, acceleration, agility, stickhandling | Rush chances, shot rate |
| Shot Generation | Offensive awareness, puck protection, release | Shot volume and share |
| Finishing | Shooting ratings, hand-eye | Goal probability per shot |
| Playmaking | Passing, vision, poise | Assist share, linemates' shot quality |
| Shot Suppression | Defensive positioning, gap control, stick checking | Opponent shot rate and quality |
| Shot Blocking | Shot blocking, strength | Blocked shots, PK value |
| Physical | Strength, body checking, balance | Hits, forecheck, net-front play |
| Possession | Faceoffs, puck protection | Faceoff %, possession share |

## Goalie ratings (14)
| Group | Ratings |
|---|---|
| Positioning | Angles, Tracking (through traffic, screens) |
| Save zones | Glove High, Glove Low, Blocker High, Blocker Low, Five Hole |
| Movement | Lateral Movement, Recovery (second saves) |
| Puck | Rebound Control, Puck Handling |
| Specialist | Breakaways (includes poke checks, shootouts) |
| Physical / Mental | Stamina, Poise |

## Goalie composites
| Composite | Built from | Drives |
|---|---|---|
| High-Danger Saving | Save zones, lateral movement, recovery | Sv% on high-danger shots |
| Perimeter Saving | Angles, tracking, size | Sv% on low and mid danger |
| Rebound Control | Rebound control | Second-chance rate after saves |
| Breakaway | Breakaways | Breakaways and shootouts |
| Puck Play | Puck handling | Small reduction in opponent forecheck chances |
| Workload | Stamina | Fatigue threshold |
| Composure | Poise + consistency trait | Game-to-game variance |

## Shot zones
Each shot gets a target zone (glove high, glove low, blocker high, blocker low, five hole), weighted by the shooter's archetype and ratings (snipers skew high). The goalie's rating in that zone adjusts the save probability. Gives goalies distinct weaknesses. Used by 03.

## Tendencies (style, not skill)
| Tendency | Who | Effect |
|---|---|---|
| Shoot vs Pass | Skaters | Shooter selection vs assist share |
| Activation | D | Joins the rush and pinches: offensive upside, more chances against |
| Physical Play | Skaters | Hit volume, penalties, forecheck |
| Depth | Goalies | How far out he plays: cuts angles, more exposed cross-crease |
| Puck Playing | Goalies | How often he plays the puck |

Shift with archetype drift (scaled by Adaptability). Coach systems can push them.

## Ceilings and projected potential
- **One ceiling per rating group** (skating, puck skills, playmaking, shooting, hockey sense, defending, physical, faceoffs; goalie groups likewise).
- Allows players like "elite shot, will never skate well". Boom and bust can happen per group.
- True ceilings are hidden during the career and **revealed after retirement** as a "what could have been" note.
- **Projected Potential** is visible: the league's noisy consensus estimate of future OVR. Updated each season, used for drafting and trades, and compared against actual peak to label busts and steals (05).

## Intangibles
All bounded and small. Visible in the UI except true ceilings.

| Intangible | Type | Affects | Changes over career? |
|---|---|---|---|
| Clutch | Trait | Small boost late in close games and playoffs | Fixed |
| Consistency | Trait | Game-to-game variance | Improves slightly with experience |
| Injury Prone | Trait (replaces Durability) | Injury hazard | Rises after serious injuries |
| Leadership | Trait | Teammate consistency, mentorship, captaincy, coach pipeline | Grows with age and tenure |
| Work Ethic | Trait | Development rate, aging resistance | Fixed |
| Temperament | Trait (replaces Discipline, Aggression) | Penalties, fights, Lady Byng | Calms slightly with age |
| Adaptability | Trait | Archetype drift rate as ratings change | Fixed |
| Loyalty | Trait | Re-signing, draft-team bias in FA | Fixed |
| Greed | Trait | Money weight in FA | Fixed |
| Spotlight Comfort | Trait | Reaction to market intensity (FA appeal, morale swings) | Fixed |
| Bloom Timing | Trajectory | Early peaker vs late bloomer | Fixed |
| Ceilings | Trajectory | Max potential per rating group | Fixed, revealed after retirement |
| Projected Potential | Trajectory (visible) | Drafting, trades, bust/steal labels | Updated each season |
| Morale | State | Small performance effect, re-signing, trade requests | Moves through the season |
| Chemistry | Relationship (pair) | Line bonus | Builds with games together |

### Trait distributions
- Default: centered on average, normal-ish spread. Extremes are rare (a 95-leadership captain is special).
- **Clutch**: tight spread around neutral (real data says clutch is mostly noise). A few players get a real edge.
- **Injury Prone**: right-skewed. Most players durable, long tail of glass players.
- **Greed**: slight skew toward money.
- **Temperament**: skewed calm, with a tail of hot heads (mostly Agitators and Enforcers).

### Trait correlations
All mild (about 0.2 to 0.3) unless noted. They nudge combinations, outliers still happen.

| Pair | Direction | Strength |
|---|---|---|
| Leadership and Work Ethic | Positive | Mild |
| Greed and Loyalty | Negative | Weak (about 0.1) |
| Leadership and Temperament | Negative (leaders are calm) | Mild |
| Consistency and Work Ethic | Positive | Mild |
| Temperament and Physical Play tendency | Positive | Mild |
| Temperament and Fighting rating | Positive | Mild |
| Consistency and Poise rating | Positive | Mild |
| Adaptability and Hockey Sense ratings | Positive | Mild |
| Spotlight Comfort and Poise rating | Positive | Mild |

Kept independent on purpose: Clutch (with everything), Injury Prone (physical players get hurt more through the injury hazard, not the trait), Bloom Timing (independent of work ethic).

### Archetype trait tilts
| Archetype | Tilt |
|---|---|
| Agitator, Enforcer | Hot temperament (Enforcer also higher fighting) |
| Matchup Forward, Grinder, Shutdown D | Higher leadership and work ethic |
| Elite Two-Way, Two-Way D | Higher adaptability |
| Dynamic Playmaker, Sniper | Slightly higher greed |
| Physical Stay-at-Home | Hot temperament, higher fighting |

### Morale
Slow-moving mood with clear reasons: small effect on the ice, big effect on contract and trade decisions.

| Band | Range | Meaning |
|---|---|---|
| Thriving | 80+ | Happy, wants to stay |
| Content | 60 to 79 | Normal, most players |
| Unsettled | 40 to 59 | Grumbling, open to leaving |
| Unhappy | 20 to 39 | Wants a change |
| Wants out | Below 20 | Trade request territory |

**Inputs (weekly)**
1. Role vs expectation (biggest): expectation from OVR and status. Scratches hurt most. Rookies expect little.
2. Team success **vs preseason projection**, not absolute. A rebuild losing as expected is neutral. Weighted more for older players.
3. Contract fairness: underpaid vs value model, scaled by greed.
4. Personal form: small streak and slump effects.
5. Coach fit: archetype vs coach system.
6. Events: extension, award, captaincy (+); traded (short dip), lost long-time linemate, stripped of C, major injury (-).

**Dynamics**
- Each player has his own **baseline** (some always happy, some always grumpy). Morale drifts back toward it weekly.
- Temperament: bigger swings. Loyalty: slower to sour on his team.
- High-leadership captain dampens teammates' negative swings.
- Partial reset toward baseline each offseason.

**Team (room) morale**
- Average of the roster, a small capped effect on everyone.
- Expectation-based like the individual input, so rebuilding teams are not punished for losing on schedule.
- Leadership and calm coaching stabilize it. Mean reversion and caps prevent losing-spiral feedback loops.

**Effects**
| Effect | Size |
|---|---|
| On-ice performance | Small, capped (a few % on composites) |
| Re-sign willingness | Large |
| Trade request flag | After sustained low morale |
| Rookie development | Via level fit (04) |

**Trade requests**: after several weeks below about 25, sooner for low loyalty. Raises AI trade likelihood, slightly lowers trade value. Clears if morale recovers. No holdouts.

**UI**: show the band plus top reasons ("Unhappy: reduced role, team losing").

## Chemistry
Full matrices in the Archetypes Reference doc.

**Two parts**
- **Fit profile (3D)**: Offense, Defense, Risk. Computed from the two players' actual ratings and tendencies; archetype matrices are baselines. Pairings can be negative on a dimension by nature (two Snipers are --- on D), so no separate clash mechanic.
- **Familiarity**: how much of the profile is realized. Never below zero. Realized effect = familiarity x fit profile.

**Units**
- D pairs: activation balance, puck transport, defensive cover, handedness (left-right pairs build faster, hidden off-side comfort), mobility.
- Forward lines: average of the three pairs (C-LW, C-RW, LW-RW) + role coverage bonus (creator, finisher, retriever, conscience) + center adjustments + off-wing one-timer bonus + speed coherence.
- PP units: separate familiarity. Roles: QB, one-timer shooter, net-front, bumper, flank playmaker. Risk = shorthanded goals against.

**Familiarity build and decay (starting values, tunable)**
- About 15 to 20 games together to reach roughly 75%, diminishing returns after.
- Apart: fades about half over half a season, never fully. Reunions rebuild fast.
- Build rate boosts: left-right D pair, shared nationality or language (small), shared history (junior, prior club, WJC or Olympic roster) as a head start, bigger head start for winning an international tournament together.
- Low line-stability coaches rarely reach full familiarity.

**Effect size (starting values, tunable)**: +++ at full familiarity is about +4 to 5% on that dimension; --- about the same downward. Noticeable over a season, never decides a game alone.

**Deployment**: CPU line builder searches combinations for best net effect (O + D) weighted by coach risk tolerance. Trailing late uses high-risk units, protecting a lead uses low-risk units.

**Other effects**: slightly more assists between linked players; losing a long-time linemate is a morale event; a former linemate on the roster is an FA utility factor; long-time duos feed recaps.

## Hometown and market
**Birthplaces**: every player has a birth city, province or state, and country, drawn from real NHL birthplace data. Each team is tagged with its metro area and home region.

| Affinity | Example | Strength |
|---|---|---|
| Hometown (same metro) | Born in Toronto, team in Toronto | Strongest |
| Home region (same province or state) | Born in Sudbury, team in Toronto or Ottawa | Medium |
| Countrymen on the roster | A Swede joining a team with three Swedes | Small (the European equivalent of hometown) |
| None | Most matchups | Zero |

**Applies to**: free agency utility (scaled by loyalty), re-signing willingness, morale (small bonus playing at home), recaps ("hometown kid" storylines). Not trades: no-trade clauses cannot be waived (06).

**Market factor (fan perception)**: each team has a market profile (07).
- **Fan intensity**: market size, passion, media pressure. Mostly fixed.
- **Fan sentiment**: how fans feel now. Moves with results vs expectations over seasons.
- FA: high intensity + positive sentiment attracts; high intensity + negative sentiment repels; low intensity is neutral.
- Morale: intensity amplifies swings both ways.
- Each player's **Spotlight Comfort** trait scales how strongly he reacts: high comfort thrives under pressure, low comfort shrinks in intense markets and prefers quiet ones.
- Recaps: "the fanbase has turned", "the city is buzzing".

## Rating aging by group (feeds 04)
- Skating declines first.
- Shooting and physical hold through the late 20s.
- Hockey sense and poise can keep improving into the 30s.

## Demographics
From the Reality DB: nationality share, height and weight by position, birth month skew, names and birthplaces per country, handedness by position.

## Jersey numbers
Preferences drawn from popular numbers first, then random.

## Generation pipeline
1. Pick position (primary, secondary), then nationality.
2. Sample archetype mix (Dirichlet around one or two dominant archetypes, using the position's archetype distribution).
3. Sample quality level, apply the blended archetype shape (02a) to ratings, tendencies and size, add noise, clamp.
4. Sample traits (distributions, correlations, archetype tilts).
5. For prospects: sample group ceilings, bloom timing and initial projected potential (05).

## Display and other settled details
- **Rating display**: main view shows OVR + composites. Details tab shows all granular ratings, tendencies and traits. Prospects show OVR + projected potential.
- **In-season ratings**: one small mid-season tick (January), mostly for young players. Aging decline stays in the offseason.
- **No Europe destination**: players do not leave for Europe. EUR stays only as a prospect development league (05).
- **Handedness by nationality**: fit from real data. Feeds D pair handedness and off-wing one-timers.
- **Right-catching goalies**: rare (a few %). Flips glove and blocker sides for shot zones.
- **Demographic drift**: nationality mix and average size drift slowly over decades, bounded and pulled back toward the modern NHL.
- **Position mix**: calibrated to real rosters and draft classes. Rosters carry extra skaters and goalies as injury backups (see roster composition, 09).
- Quick decisions (display, in-season ratings, Europe, handedness, goalie catching hand, demographic drift, position mix)
