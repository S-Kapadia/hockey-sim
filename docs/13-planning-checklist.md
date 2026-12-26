# 13 Planning Checklist and Progress

Everything to plan before building, with status.
- **[x]** settled (see the doc in brackets)
- **[ ]** still open
- Tags: **[D]** design decision, **[P]** parameter or formula, **[F]** fit from real data, **[V]** real-world fact to verify, **[E]** engineering decision

## Progress at a glance
| Area | Status |
|---|---|
| 0. Foundations | Architecture, stack, repo layout, calendar, state machine, RNG settled. Schema, params format, testing open |
| 1. League setup | Mostly open |
| 2. Player model | Ratings, composites, OVR, archetypes, shapes, traits settled. Morale, chemistry, hometown, quick decisions in progress |
| 3. Game sim | E2 implementation complete; D3 calibration items remain |
| 4. Development | Formula structure, level fit, ceilings settled. Parameters open |
| 5. Draft and prospects | Pool rules, callups, projected potential, boom/bust settled. Parameters open |
| 6. Contracts | Rules mostly settled. Models and parameters open |
| 7. League ops | Calendar, schedule approach, flavour settled. Parameters open |
| 8. Coaches | Concept settled. Parameters open |
| 9. Front office AI | Concept settled. Trade model open |
| 10. History | Awards, voting, HoF, recaps settled. Weights open |
| 11. Data | Sources and enablers listed. E5 calibration targets set; other work open |
| 12. App | Stack, DBs, pages settled. Design direction open |

Current position: E3 (league advancement and schedule) complete; D3 calibration items are listed under the E3 report in `docs/PROGRESS.md`.

---

## 0. Foundations and engineering
- [x] [E] Architecture: Java 21 engine + Spring Boot API + Vite React, Python for
      data/fits/calibration, local only (12, 14). Switched from Rust for hireability
- [x] [E] Databases: SQLite per league, DuckDB Reality DB, params files (12)
- [x] [E] Repo layout: monorepo, Gradle multi-module Java engine (14)
- [x] [E] RNG: one seeded stream per (subsystem, season), Java splittable generators (14)
- [x] [E] Time model: real calendar with weekdays and start slots, no time zones (14)
- [x] [E] Phase state machine and daily loop (14)
- [x] [E] Batching: all games on a date in one batch (14)
- [x] [E3] Wire scheduled game simulation into `League.advance` date transitions
- [x] [E3] Replace the placeholder schedule and add schedule-aware back-to-back handling; goalie back-to-back/fatigue calibration follows in D3
- [x] [E] Save/load: one SQLite file per league + seed (12)
- [x] [E] Schema design: table groups, snapshots, stored composites, wide ratings, stat components, game log retention, generated players as UDFA, deaths, league and team history, news feed, notable performances, power rankings, earnings (00)
- [ ] [E] Exact SQL, indexes, migrations (at build time) -> E0
- [x] [E] Params: authored TOML, fitted JSON, tuned TOML; league config separate; versioned and validated (14)
- [ ] [E] Performance budget per season and per 50 seasons (targets in 12, to confirm) -> E0
- [x] [E] Testing: unit, determinism, invariants, calibration regression, golden league, long-run drift, benchmark (14)
- [x] [E] Debug tools: game, player, trade inspectors, calibration and season health reports; CLI first (14)
- [x] [E] Build ownership: The core is built modularly; Samay owns future
      features; extension seams (TeamController, trade proposals, repositories,
      events) (14, 16)

## 1. League setup (year 1)
- [x] [D] Fictional players generated from real team templates (01)
- [x] [D] Parody team name table, real names as fallback (01)
- [x] [D] Starting season 2026-27, configurable (01)
- [x] [D] Parody team names (07)
- [ ] [V] Current conference and division alignment -> E1
- [ ] [F] Real team templates: age pyramid, archetype mix, cap structure, team state -> D2
- [ ] [P] Roster composition at start (23-man + pool size per team) -> E1
- [x] [P] Initial draft pick ownership: every team owns its own picks
- [x] [D] Real rivalries seeded at moderate strength (07)
- [x] [D] Blank history; fictional draft info for existing players; legacy HoF points for veteran stars (01, 10)
- [x] [D] Slot-matched rosters and prospect pools, generated FA vets, own picks, fictional coaches (01)
- [ ] [P] Initial coaches, GMs, captains, lines, chemistry -> E1

## 2. Player model
- [x] [D] Layers: identity, role, ability, style, personality, trajectory (02)
- [x] [D] 24 skater ratings, 12 goalie ratings (02)
- [x] [D] Composites drive the sim, granular ratings give identity (02)
- [x] [D] OVR = value to team, position-weighted composites (02)
- [x] [D] OVR scale tiers 97+ down to below 45 (02)
- [x] [D] Archetypes: 11 forward (shared C/W pool), 6 D, 3 G, with frequencies (02, Archetypes Reference)
- [x] [D] Quality vs shape, shape profiles on +++ to --- scale (02a)
- [x] [D] Archetype drift with Adaptability trait (02)
- [x] [D] Shot zones (02)
- [x] [D] Tendencies: shoot/pass, activation, physical play, goalie depth, puck playing (02)
- [x] [D] Intangibles list (02)
- [x] [D] Trait distributions, correlations (greed vs loyalty weak), archetype tilts (02)
- [x] [D] Ceilings per rating group, hidden, revealed after retirement (02)
- [x] [D] Projected potential visible, stored at draft for bust/steal labels (02, 05)
- [x] [D] Secondary positions, very rare F/D swaps, natural off-wing (02)
- [x] [D] Size sampled jointly with ratings, weight rises early 20s (02)
- [x] [D] Jersey numbers: popular first, then random (02)
- [x] [D] #4 Morale: bands, inputs, individual baselines, expectation-based team morale, trade requests (02)
- [x] [D] #5 Chemistry: 3D fit profile (O/D/Risk) x familiarity, D and forward matrices, build/decay, nationality and history boosts (02, Archetypes Reference)
- [x] [D] #6 Hometown affinity levels, market factor (fan intensity + sentiment), Spotlight Comfort trait (02, 07)
- [x] [D] No-trade clauses: rare, full only, never waivable (06)
- [x] [D] Rating display: OVR + composites main, granular in details, prospects OVR + projected potential (02)
- [x] [D] One small mid-season rating tick in January (02, 04)
- [x] [D] No Europe destination; EUR only as a prospect league (02)
- [x] [D] Handedness by nationality (02)
- [x] [D] Right-catching goalies, rare (02)
- [x] [D] Gentle bounded demographic drift (02)
- [x] [P] Position mix calibrated to real rosters, with injury backups (02, 09)
- [ ] [P] Composite and OVR weights -> D3
- [ ] [P] Bloom timing and peak age distributions -> D2
- [ ] [F] Nationality, height, weight, birth month, handedness, names, birthplaces -> D2
- [x] [F] Archetype assignment from authored scoring recipes and weighted style features; position shares remain starting values (02)

## 3. Game sim
- [x] [D] Output: scoring summary only, shots and TOI under the hood (03)
- [x] [D] Approach: team rates by state, shot sampling, goal probability, attribution (03)
- [x] [D] Shot zones (02)
- [x] [D] Three Stars per game (10)
- [x] [D] Lines auto-sorted, re-sort every ~10 games or on injury (03)
- [x] [D] Shift-segment model (about 45 s segments) (03)
- [x] [D] Full stat list incl. hits, hits taken, blocks, takeaways, giveaways, faceoffs by zone, shot types, goalie zone sv%, clutch goals, shootout, GAR/WAR (03)
- [x] [D] In-game injuries: player leaves, minutes redistributed, no in-game replacements (03)
- [x] [D] Sim math structure: base rate x effects, measured vs tuned, data requirements (03b)
- [x] [D] Separate F and D shift clocks; home last change; score-driven deployment (03b)
- [x] [D] 5 danger tiers; goalie form drifts within games; rebounds can be shots, scrambles or whistles; Agitators can start fights; coincidental minors (03b)
- [x] [D] Quality of competition: include if easy at build time, else later (03)
- [ ] [P] GAR/WAR formula -> D3
- [x] [P] Line ratings to shot rate function -> E2, tuned in D3 (03b)
- [x] [P] Danger tiers and base goal rates -> D2c (fit 2026-12-14, `params/fitted/base_rates.json` + `docs/reports/d2c-base-rates.md`)
- [x] [P] Shooter and goalie adjustment form -> E2, tuned in D3 (03b)
- [x] [P] TOI by line, pair, PP and PK units -> D2c (fit 2026-12-14, split by state; PP/PK via exact interval overlap)
- [x] [P] Penalty model -> E2, tuned in D3 (03b)
- [x] [P] Score-state rates and empty-net timing -> E2; tune residual score/home-ice effects in D3
- [x] [P] On-ice players per goal (plus/minus) -> E2 (03b)
- [x] [P] 3v3 OT, shootout, playoff OT -> E2, rates from D2c (03b)
- [x] [P] Goalie starts and back-to-backs -> E3; goalie fatigue effect -> D3
- [ ] [F] Goalie save-zone probabilities remain authored in `params/authored/save_zone_mix.toml` until shot-to-net-zone labels are available (03b, 11)
- [ ] [P] Clutch, consistency, chemistry, coach system, morale effect sizes -> D3
- [ ] [F] Calibration targets -> D2, used in D3; include 84-game F/D goals and assists leader ranks, 50-goal scorers, position-specific assists/goal, and plus/minus leader ranks 1 and 10 (report-only until D3)
- [ ] [P] D3 calibration follow-up: reduce plus/minus leaders (two-seed first-place mean +64 vs Reality +53) and raise top-pair D EV TOI share (37.2% vs D2c 39.6%)
- [ ] [P] Recheck thin bottom roster tiers and healthy depth from E1 generation in D3/E5; record the results before considering any composition changes

## 4. Development and lifecycle
- [x] [D] Development formula structure, per rating group toward group ceilings (04)
- [x] [D] Level fit: overmatched, matched, dominating (04)
- [x] [D] Scratches give no development (04)
- [x] [D] Rating aging by group (02, 04)
- [x] [D] Career-ending injuries and "never the same" (04)
- [x] [D] Retirement triggers HoF, retired numbers, coach pipeline, ceiling reveal (04)
- [x] [D] In-season development tick: one small January tick (04)
- [x] [D] No Europe exit for aging vets (02)
- [ ] [F] Age curves by position, archetype, rating group -> D2
- [ ] [P] Term magnitudes, jump/collapse odds -> E4, tuned in D3
- [ ] [P] Pool development rate per league -> E4, tuned in D3
- [ ] [F] Injury types, durations, hazards -> D2
- [ ] [P] Retirement model -> E4, tuned in D3

## 5. Draft, prospects, World Juniors
- [x] [D] Pool: 4 seasons skaters, 6 goalies, flat (05)
- [x] [D] Callups permanent; elite picks skip the pool (05)
- [x] [D] Callup rule: real minutes, dominating, or expiring (05)
- [x] [D] Two callup windows: preseason and January (after the mid-season rating tick) (05, 14)
- [x] [D] FA pool alive all season, emergency signings, unsigned retirement at offseason (04, 06)
- [x] [D] AHL step at 20 for junior players (05)
- [x] [D] Five bust sources, steals (05)
- [x] [D] Projected potential drives the draft (05)
- [x] [D] WJC: U23 with fewer than 25 NHL games, brownshirt fillers (05)
- [x] [D] Best prospect award per league (05)
- [x] [D] Pool players unsigned, no cap hit; ELC at callup (06)
- [x] [D] Pool hard limit 30; 50-contract limit (roster + AHL-stage pool) to test (05)
- [ ] [P] Draft class size and nationality/league mix -> D2, applied in E5
- [x] [P] Draft age and ceiling distributions, projection noise -> E5, tuned in D3 (05)
- [ ] [V] Draft lottery rules -> E5
- [ ] [F] NHLe factors -> D2
- [ ] [P] WJC format and effect sizes -> E5, tuned in D3

## 6. Contracts, cap, free agency
- [x] [D] Contract rules: ELC, RFA/UFA at 27 or 7 seasons, max 20% AAV, NTC/NMC (06)
- [x] [D] Buyouts keep the full cap hit (06)
- [x] [D] No offer sheets, no waivers (06)
- [x] [D] FA utility model factors (06)
- [x] [D] FA asking price decays the longer a player is unsigned (06)
- [x] [D] Year 1 backdated contracts (06)
- [ ] [V] Cap, floor, minimum, ELC rules, term limits under the new CBA -> E5
- [x] [D] No qualifying offers for RFAs (06)
- [ ] [F] Contract value model -> D2
- [ ] [P] FA weights, decay rates, cutoff -> E5, tuned in D3
- [ ] [P] Team bidding, cap compliance, roster and contract limits -> E5

## 7. League ops
- [x] [D] 32 teams, 84 games, divisional playoffs (01)
- [x] [D] Real calendar, weekday density, start slots (07, 14)
- [x] [D] Heuristic schedule generator first, MIP later (07)
- [x] [D] Trades frozen until game 20 in season 1, then real calendar (07)
- [x] [D] Olympics every 4 years, February break (07)
- [x] [D] Captains, rivalries, jersey numbers, retired numbers (07)
- [x] [V] 84-game split, tiebreakers, playoff seeding -> E3
- [x] [D] All-Star rosters as an honour, no game (10)
- [x] [P] Calendar dates and deadline date -> E3; trade volume tuned in D3 (E6)
- [ ] [P] Olympic format and eligibility -> E7
- [x] [P] Captain, rivalry, retired number formulas -> E3

## 8. Coaches
- [x] [D] Ratings, effects, tracked stats, carousel (08)
- [x] [D] Player to coach pipeline (08)
- [x] [D] Coach development: mostly static; gains from coaching leaders, postseason, early experience; declines from bad experiences, stale tenure, age (08)
- [ ] [P] Distributions, effect sizes, firing hazard, hiring logic -> E6, tuned in D3

## 9. Front office AI
- [x] [D] GM personalities, team state, decision list (09)
- [x] [D] Trades: team-perspective valuation (no GM disagreement), needs, coach fit, deal search, two-team only, no retained salary, pick protection only, volume calibrated, retro-grades, transaction and pick history (09)
- [x] [D] Coaching styles (9) with archetype fit matrix; coach style drives team building (08, 09)
- [x] [D] No GM-specific valuation biases anywhere; GMs differ only in aggressiveness, patience, loyalty (09)
- [x] [D] Roster emergencies: scratches, then emergency FA signings; IR/LTIR free roster spots; no callups outside windows (06, 09)
- [ ] [P] Asset value model, trade generation, acceptance thresholds -> E6, tuned in D3
- [x] [P] Deployment rule -> E2 (03b); cap management, buyouts and goalie depth -> E6

## 10. History and narrative
- [x] [D] Award list, simulated voters, bounded biases with slow drift (10)
- [x] [D] Honours, All-NHL teams, international honours (10)
- [x] [D] HoF decided at retirement (10)
- [x] [D] Recaps: storyline detector + template or LLM writer (10)
- [ ] [F] Voter feature weights -> D2
- [ ] [P] HoF score, records list, storyline thresholds, templates -> E7, tuned in D3
- [ ] [E] LLM recap integration -> A3

## 11. Data and calibration
- [x] [D] Sources and enabler projects listed (11)
- [x] [D] Data window: 2019-20 onward, pace-normalized, COVID exceptions for home ice and schedule (11)
- [x] [E] Scraping plan: sources, phases, caching, pipeline, known gaps (11)
- [x] [E] D1 scraper built and full scrape complete (2026-12-12): all 7 completed seasons (2019-20 to 2025-26) + 2026-27 rosters/prospects/players at 100% coverage
- [ ] [D] Contracts data source (decide at build time; model in % of cap, recent signings weighted) -> D2
- [x] [D] No offer sheets (06)
- [ ] [E] Reality DB schema, params versioning -> D2 (clean-table schema + DuckDB views built 2026-12-13 under `tooling/reality/`, D2a/D2b; first fitted params file (`params/fitted/base_rates.json`) written 2026-12-14 by `tooling/fits/`, D2c base rates -- a real versioning scheme for fitted/tuned outputs is still open)
- [x] [P] E5 tier stability, late-round conversion and draft success targets (11)
- [ ] [P] Remaining calibration metrics, tolerances, tuned parameters -> D3
- [ ] [P] Tune the schedule daily game-count spread from the current 3–11 range toward realistic 1–16 game nights, retaining weekday shares and team rest constraints -> D3
- [ ] [P] Fit injury duration and event rate from Reality data; E3 authored duration bands are placeholders -> D3
- [ ] [P] Fit the goalie fatigue effect against workload and save outcomes -> D3

## 12. App
- [x] [D] Pages and sim controls (12)
- [x] [E] Spring Boot serves the built frontend, one local process (12)
- [x] [D] Visual design: Hockey GM style, dark mode (12)
- [ ] [P] Exact stat tables, charts, filters -> A2
- [x] [E] A1 API endpoints, background sim progress, and multi-league viewer -> A1; exact stat tables, charts, and filters remain A2
