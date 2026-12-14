# 01 Vision and Scope

## Vision
A fast, sim-only hockey universe that behaves like the modern NHL. Fictional players, real league structure, calibrated stats, and real role diversity (Lowry-type grinding centers, two-way playmaking wingers, puck-moving defencemen). You watch decades unfold through stats, awards, history and season recaps.

Inspired by ZenGM Hockey. Main fixes over it:
- Roles are not locked to position. Archetypes are soft blends sampled from real data.
- Stats are calibrated against real NHL distributions, not just "plausible".
- Deeper lifecycle: boom/bust prospects, mentorship, morale, career-ending injuries, coaches with careers, HoF.

## Pillars
1. **Realism**: every system is calibrated against a Reality DB of real NHL data.
2. **Role diversity**: archetypes drive generation, attribution and awards.
3. **Speed**: a full season sims in under a second.
4. **Emergent stories**: steals, busts, robbed award finalists, dynasties, rivalries.
5. **Automation first**: no user GM actions yet. Every decision is automated. User GM comes later.
6. **Bounded hidden effects**: traits, chemistry, biases and morale are small, capped parameters. None can push stats away from NHL reality.

## League structure
- 32 teams, 2 conferences, 4 divisions. No expansion.
- 84-game regular season. Loser point for OT/SO losses.
- Divisional playoff format: top 3 per division plus 2 wild cards per conference, best-of-7.
- Current NHL draft lottery rules (verify before hardcoding).
- Hard cap and floor (see 06).
- Olympics every 4 years, World Juniors every year (see 05, 07).

## Year 1
- **Starting season: 2026-27** (configurable). Templates come from real 2026-27 rosters. Current real conference and division alignment (verify at build).
- All players are fictional.
- **Slot-matching**: each real roster spot becomes a fictional counterpart with the same position, similar age, similar quality tier and archetype, similar cap hit, plus noise (tier +-1, reshuffled archetype blends, random names, nationalities and traits). Teams feel like their real counterpart without cloning anyone.
- **Prospect pools**: slot-matched from each team's real prospect pool.
- **Free agent pool**: generated unsigned vets and depth players.
- **Draft picks**: every team owns its own picks.
- **Coaches and GMs**: fictional; coach style inferred from how the real team plays, ratings random.
- **Contracts**: backdated (06).
- **Chemistry**: generated tenure with the team; overlapping teammates start with some familiarity.
- **Rivalries**: real ones seeded at moderate strength (07).
- **History: blank.** No past seasons, awards or records. Existing players still get fictional draft info (year, round, pick or undrafted) consistent with age and quality.
- **Legacy HoF points**: veterans who are stars get pre-credited HoF career points based on age and quality, standing in for the career they had before year 1. Their stat history still starts blank.
- Team names come from a parody name table the user fills in, with real names as fallback.

## In scope
Player generation, game sim (scoring summary output), development and aging, injuries, morale, retirement, draft and prospect pool, contracts and cap, free agency, automated trades, coaches, awards and voting, HoF, records, captains, rivalries, jersey numbers, international play, season recaps, browser app.

## Out of scope (for now)
User GM actions, scouting fog, expansion, holdouts, rule changes, real players, waivers (releases go straight to FA), offer sheets.

## Stack
- **Engine**: Java 21+ library (Gradle module).
- **API**: Spring Boot (single service, calls the engine in the same JVM, serves the frontend).
- Chosen over Rust for hireability: a Java + Spring Boot backend, React + TypeScript
  frontend and Python data/ML pipeline matches common SWE roles, and the interesting
  engineering (sim engine, state machine, trade AI) lives in Java.
- **Frontend**: Vite + React + TypeScript.
- **Storage**: SQLite per league (save file), DuckDB Reality DB (dev only), params as versioned files.
- **Tooling**: Python for scraping, fitting, calibration (Optuna) and recaps (LangChain).
- **Deployment**: local only.
- Full details in 12.

## Doc map
| Doc | Topic | Depends on |
|---|---|---|
| 00 | Data model (glue for all docs) | none |
| 01 | Vision and scope | none |
| 02 | Player model | 00, 11 |
| 02a | Archetype shape profiles | 02 |
| 03 | Game sim | 00, 02, 08 |
| 04 | Development and lifecycle | 00, 02, 03, 08 |
| 05 | Draft, prospects, World Juniors | 00, 02, 04 |
| 06 | Contracts, cap, free agency | 00, 02, 04 |
| 07 | League ops (schedule, playoffs, trades calendar, Olympics, flavour) | 00, 03, 06 |
| 08 | Coaches | 00, 04 |
| 09 | Front office AI | 00, 05, 06, 07 |
| 10 | History and narrative (awards, HoF, records, recaps) | 00, 03, 04 |
| 11 | Data and calibration | none |
| 12 | App architecture and UI | all |
| 13 | Planning checklist and progress | all |
| 14 | Engine foundations (repo, calendar, state machine, RNG) | 12 |

## Systems to deep-dive next
- Game sim math (03)
- Development formula tuning (04)
- Trade value model (09)
- Goalie model (02, 03)
- Free agency utility weights (06)
- Award voter features (10)
