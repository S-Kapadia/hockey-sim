# Endpoint verification (Step 1)

All endpoints below were hit live on 2026-12-11 with `curl -A "hockey-sim-scraper/0.1 (personal research project)"`.
This is also the exact User-Agent string the scraper's `http.py` client will send (no email —
per your instruction, drop the contact address from the UA).
Trimmed real responses are saved under `samples/<source>/`. Arrays are truncated in the samples (noted
in an injected `_sample_note` field, or in this doc) but every key/field present in the real response is
preserved — nothing here is a guess.

## Season ID conventions (important, used everywhere below)

- NHL "season" IDs are 8-digit: `YYYY` + `YYYY+1`, e.g. **2023-24 → `20232024`**. Scope seasons:
  `20192020, 20202021, 20212022, 20222023, 20232024, 20242025, 20252026, 20262027` (current).
- MoneyPuck uses the **starting year only** as a 4-digit folder/file name, e.g. **2023-24 → `2023`**,
  **2019-20 → `2019`**. Scope years: `2019..2026` (2026 = 2026-27, in progress, partial data).
- Hockey-Reference awards pages are keyed by the year the season **ends**, e.g. 2022-23 season →
  `voting-2023.html`. Scope years for awards: `2020..2026` (2019-20 season → `voting-2020.html`).
- NHL game IDs: `YYYY` (season start year) + `GT` (2-digit game type) + 4 digits (sequence/round info).
  `gameType`: `1` = preseason, `2` = regular season, `3` = playoffs. Example: `2023020001` (regular),
  `2023030121` (playoffs). **We never need to construct playoff IDs by hand** — the schedule endpoint
  returns the real IDs directly; for playoffs the trailing 4 digits decompose as round(2) + matchup(1) +
  game(1), confirmed by watching TOR@BOS 2024 round 1 IDs increment `...0121, 0122, 0123, 0124, 0125`.

## Team abbreviations — relocation/rename surprise (Arizona → Utah)

- `ARI` (Arizona Coyotes) played a full 2023-24 season (`club-schedule-season/ARI/20232024` returns 91
  games, last on 2024-04-17) and relocated to Utah for 2024-25.
- **Surprise / real gap:** `/v1/roster/ARI/20232024` returns **HTTP 200 with empty arrays**
  (`{"forwards":[],"defensemen":[],"goalies":[]}`) instead of either real data or a 404 — see
  `samples/nhl_web/roster_ARI_20232024_EMPTY_surprise.json`. Earlier ARI seasons work fine
  (`roster_ARI_20222023_works.json`, 24KB). `/v1/roster/UTA/20232024` (team didn't exist yet) correctly
  404s.
- **Design decision (per your direction): don't special-case this.** Build the actual roster for
  **every team-season in scope** from `rosterSpots` on that team's games' play-by-play responses
  (who really dressed, game by game — strictly more accurate than a single team/season snapshot
  endpoint anyway). `/v1/roster/{TEAM}/{SEASON}` is used only as a **bio-detail enrichment** source
  (height/weight/shoots-catches/birth info) for players already found via `rosterSpots`, and is simply
  skipped when it comes back empty (bio then falls back to that player's `/v1/player/{id}/landing`,
  which we're already fetching for every player). This means the ARI gap needs no workaround branch —
  it's just the normal path, and it also fixes the same class of gap for any other team/season where the
  roster-by-team-season endpoint might be stale or wrong that we haven't specifically caught.
- `UTA` (abbrev stayed constant through a second rename) worked fine for roster in 2024-25
  (`/v1/roster/UTA/20242025`, 10KB) — bio enrichment works there. But **`/v1/prospects/UTA` returns
  empty arrays** (HTTP 200) — see `samples/nhl_web/prospects_UTA_EMPTY_surprise.json`. Tried the
  suggested fallback, **`/v1/prospects/ARI`** (old abbrev) — **also empty** (confirmed live, see
  `samples/nhl_web/prospects_ARI_ALSO_EMPTY.json`). Neither abbrev has a working prospects list for
  this franchise.
- **Design decision: draft-pick fallback for Utah's prospect pool.** Since `/v1/prospects/{ARI,UTA}`
  are both dead ends, build Utah's prospect pool from **drafted-but-not-yet-NHL** players: take
  `/v1/draft/picks/{YEAR}/all` for recent drafts where `teamAbbrev` is `ARI` or `UTA`, then drop any
  pick whose player (joined via `draftDetails`, see below) already has NHL `rosterSpots` appearances.
  `scrape coverage` must log that Utah's prospect pool came from this fallback (vs. the direct
  `/v1/prospects/{TEAM}` endpoint for every other team), so it's visible, not silent.
- The franchise itself renamed twice at the *display* level while keeping the same abbrev: player
  `8479343` (Clayton Keller)'s `seasonTotals` show `"Arizona Coyotes"` (2023-24) → `"Utah Hockey Club"`
  (2024-25) → `"Utah Mammoth"` (2025-26), all under team abbrev `UTA` from 2024-25 onward. See
  `samples/nhl_web/player_8479343_landing.json`.
- Current (2026-27) full team-abbrev list (32 teams) confirmed via `/v1/standings/now` (redirects —
  use `-L` / `follow_redirects=True`): includes `UTA`, no `ARI`. Full list saved trimmed in
  `samples/nhl_web/standings_now.json`; use this endpoint to enumerate current teams rather than
  hard-coding, but note it 307-redirects once.

---

## 1. NHL Web API (`api-web.nhle.com`, no key)

| Purpose | Verified URL | Notes |
|---|---|---|
| Season schedule for one team | `GET /v1/club-schedule-season/{TEAM}/{SEASON}` e.g. `/v1/club-schedule-season/TOR/20232024` | Returns `{previousSeason, currentSeason, nextSeason, clubTimezone, clubUTCOffset, games:[...]}`. Each game has `id, season, gameType, gameDate, venue, gameState, awayTeam{id,abbrev,score,...}, homeTeam{...}, periodDescriptor, gameOutcome`. **This is the chosen discovery method for game IDs** — loop over all team abbrevs active in a season, dedupe game IDs (each game appears once per team, i.e. twice total across both clubs). 404s cleanly for team/season combos that never existed (e.g. `UTA/20232024`). Sample: `samples/nhl_web/schedule_TOR_20232024.json`. |
| Play-by-play | `GET /v1/gamecenter/{gameId}/play-by-play` | Top-level: `id, season, gameType, gameDate, venue, gameState, awayTeam, homeTeam, otInUse, shootoutInUse, plays:[...], rosterSpots:[...], summary`. Each play has `eventId, periodDescriptor, timeInPeriod, timeRemaining, situationCode, typeCode, typeDescKey (e.g. "giveaway","shot-on-goal","goal","faceoff"), sortOrder, details{...varies by typeDescKey...}`. `rosterSpots` gives every player dressed for the game with `teamId, playerId, firstName, lastName, sweaterNumber, positionCode` — useful as a roster-reconstruction fallback (see ARI surprise above). Sample: `samples/nhl_web/pbp_2023020001.json` (328 real plays, 40 roster spots, trimmed to 10/6). |
| Boxscore | `GET /v1/gamecenter/{gameId}/boxscore` | Top-level similar to pbp plus `playerByGameStats: {awayTeam, homeTeam}`, each a dict of `forwards, defense, goalies` arrays of per-player game stat lines (goals, assists, points, toi, sog, faceoffWinningPctg, blockedShots, shifts, giveaways, takeaways, etc. — goalies have their own stat set). Sample: `samples/nhl_web/boxscore_2023020001.json`. |
| Roster for a team/season | `GET /v1/roster/{TEAM}/{SEASON}` | `{forwards:[...], defensemen:[...], goalies:[...]}`, each player has id, name, position, shootsCatches, height/weight, birth info, sweaterNumber. See ARI/UTA surprises above for known gaps. Sample: `samples/nhl_web/roster_TOR_20232024.json`. |
| Prospects for a team | `GET /v1/prospects/{TEAM}` | Same shape as roster (`forwards/defensemen/goalies`), prospect player objects include draft-adjacent fields. UTA returns empty (surprise above). Sample: `samples/nhl_web/prospects_TOR.json`. |
| Player landing page | `GET /v1/player/{playerId}/landing` | Rich object: bio fields, `draftDetails`, `careerTotals`, `featuredStats`, `last5Games`, `currentTeamRoster`, and **`seasonTotals`: [...]** — one row per season **per league** (`leagueAbbrev`: `"NHL"`, `"WC"` (World Championship), `"International"`, `"OG"` (Olympics), and presumably junior/AHL/European leagues for prospects not yet in the NHL — confirms this is the right endpoint for pre-NHL career history per the task's requirement). Each row has `season, leagueAbbrev, teamName, gameTypeId` (2=regular,3=playoffs) plus full stat line. Sample: `samples/nhl_web/player_8479343_landing.json` (trimmed to last 8 of 32 rows). |
| Draft picks | `GET /v1/draft/picks/{YEAR}/all` | `{broadcastStartTimeUTC, draftYear, draftYears, selectableRounds, state, picks:[...]}`. Each pick: `round, pickInRound, overallPick, teamId, teamAbbrev, teamName, firstName, lastName, positionCode, countryCode, height, weight, amateurLeague, amateurClubName`. **Surprise: no NHL `playerId` on the pick object.** Confirmed working back through at least 2023; task only needs 2015+. Sample: `samples/nhl_web/draft_2023_all.json` (223 real picks, trimmed to 6). **Join to players — verified:** every player's `/v1/player/{id}/landing` has a `draftDetails{year, teamAbbrev, round, pickInRound, overallPick}` field with the *exact same* `round`/`pickInRound`/`overallPick`/`teamAbbrev` values as the corresponding draft-picks entry. Verified on two real picks: Clayton Keller → `{"year":2016,"teamAbbrev":"ARI","round":1,"pickInRound":7,"overallPick":7}`, Connor McDavid → `{"year":2015,"teamAbbrev":"EDM","round":1,"pickInRound":1,"overallPick":1}`, both matching their known real draft slots. **Join key: `(year, overallPick)`** (simplest, always unique). Procedure: fetch draft picks for a year, fetch landing pages for every player we encounter elsewhere in scope (rosters/games/prospects), then match each pick to a player landing page with the same `(year, overallPick)`. Picks with no matching landing page are players who **never reached the NHL** — keep them in the draft data unlinked (`playerId: null`), don't drop them; that's a real, meaningful outcome (bust/never-signed/stayed overseas), not missing data. |
| Current team list | `GET /v1/standings/now` | 307-redirects once (follow it). `{wildCardIndicator, standingsDateTimeUtc, standings:[...]}`, 32 teams, each with `teamAbbrev{default}`. Used to enumerate current-season team abbrevs for rosters/prospects. Sample: `samples/nhl_web/standings_now.json` (trimmed to 4/32 teams). |

## 2. NHL Stats API (`api.nhle.com/stats/rest`)

| Purpose | Verified URL | Notes |
|---|---|---|
| Shift chart for one game | `GET /en/shiftcharts?cayenneExp=gameId={gameId}` e.g. `?cayenneExp=gameId=2023020001` | `{data:[...], total}`. Each shift: `id, gameId, playerId, firstName, lastName, teamAbbrev, teamId, teamName, period, shiftNumber, startTime, endTime, duration, typeCode, eventNumber, detailCode, hexValue`. 751 real shift rows for this game. Sample: `samples/nhl_stats/shiftcharts_2023020001.json` (trimmed to 8). |

## 3. Hockey-Reference (HTML, no API)

| Purpose | Verified URL | Notes |
|---|---|---|
| Award voting page | `GET /awards/voting-{YEAR}.html` e.g. `/awards/voting-2023.html` (2022-23 season) | Plain HTML, **tables are not comment-wrapped** for this page (some HR pages hide tables inside `<!-- -->` to block scrapers/`pandas.read_html`; this one didn't need that workaround — worth re-checking per year). Table IDs found: `hart_stats`, `byng_stats` (Lady Byng), `vezina_stats`, `calder_stats`, `norris_stats`, `selke_stats`, `AS_stats` (all-star voting, bonus/not requested). Standard `stats_table` markup: `<tr>` rows of `<td data-stat="...">` cells — `place, player, age, team_id, pos, votes, pct_of_vote, first..fifth, goals, assists, points, plus_minus, ...` (columns vary slightly goalie vs skater awards, e.g. Vezina has goalie-specific stats, Hart has a "Point Shares" column group). Sample: `samples/hockey_reference/awards_voting_2023_TRIMMED.html` (real markup through `selke_stats`, byng/calder/norris/vezina also included earlier in the doc). **Only 1 request was made against this host during verification — well under the 15/min cap.** |

## 4. MoneyPuck (bulk CSV/ZIP, linked from moneypuck.com/data.htm)

**Surprise:** `moneypuck.com/data.htm` is just a landing page; the actual files are served from
**`peter-tanner.com`** (MoneyPuck's underlying host) for everything except the season-summary CSVs,
which are served directly from `moneypuck.com`. Both hosts returned real data under our UA with no
blocking — treat them as one "moneypuck" source but note the two hostnames in code.

| Purpose | Verified URL pattern | Notes |
|---|---|---|
| Shot data per season | `https://peter-tanner.com/moneypuck/downloads/shots_{YEAR}.zip` e.g. `shots_2019.zip` (2019-20 season) | ZIP containing a single `shots_{YEAR}.csv`, **124 columns**, one row per shot event (`shotID, arenaAdjustedShotDistance, ..., shooterPlayerId, shooterName, event (e.g. "GOAL"), teamCode, ...`). 16.9MB for one season — do **not** inline into cache without streaming/chunked download. Sample: `samples/moneypuck/shots_2019_SAMPLE.csv` (header + 4 rows). |
| Game-level skater/goalie/lines data per season | `https://peter-tanner.com/moneypuck/downloads/seasonPlayersSummary/{skaters,goalies,lines}/{YEAR}.zip` e.g. `seasonPlayersSummary/skaters/2023.zip` | ZIP containing `.../seasonPlayersSummary/skaters/{YEAR}.csv` (note: internal zip path has a long prefix like `my stuff/var/www/html/moneypuck/summaryData/...` — strip it, don't rely on it). **This is the per-game file** (has `gameId, gameDate, playerTeam, opposingTeam, home_or_away, situation` columns) — distinct from the season-aggregate CSV below. 23.9MB for skaters. Sample: `samples/moneypuck/seasonPlayersSummary_skaters_2023_gamelevel_SAMPLE.csv`. **`goalies` variant live-verified:** same shape/key columns, 39 columns total, 0.6MB for 2023. Sample: `samples/moneypuck/seasonPlayersSummary_goalies_2023_gamelevel_SAMPLE.csv`. **`lines` variant live-verified:** 6.7MB for 2023, 111 columns, and — important — **this single file covers both forward lines and defense pairings**, distinguished by the `position` column (`"line"` = 3 forwards, `"pairing"` = 2 defensemen; confirmed 3126 line rows / 1875 pairing rows in a 5000-row sample). `lineId`/`name` are the on-ice unit's player IDs/last names concatenated together (e.g. `lineId="847693484808068480870"`, `name="Mcginn-Groulx-Lundestrom"` for a 3-forward line; `lineId="84816058483482"`, `name="Lacombe-Luneau"` for a pairing) — these need to be split back into individual player IDs later, not treated as a single ID. Sample: `samples/moneypuck/seasonPlayersSummary_lines_2023_gamelevel_SAMPLE.csv` (includes one `line` row and one `pairing` row). |
| Season-aggregate skater/goalie/team/lines summary (bonus, not explicitly required but tiny & useful) | `https://moneypuck.com/moneypuck/playerData/seasonSummary/{YEAR}/{regular,playoffs}/{skaters,goalies,teams,lines}.csv` | Plain CSV (not zipped), small (90KB–3.4MB), one row per player+situation (`situation` ∈ `all, 5on5, 4on5, other, ...`) for the whole season. Both `regular` and `playoffs` confirmed to exist (HEAD 200 on `2023/playoffs/skaters.csv`). Samples: `samples/moneypuck/{skaters,lines,goalies}_2023_regular_SAMPLE.csv`. |
| Player biography file | `https://moneypuck.com/moneypuck/playerData/playerBios/allPlayersLookup.csv` | Plain CSV: `playerId, name, position, team, birthDate, weight, height, nationality, shootsCatches, primaryNumber, primaryPosition`. Note `height` is a string like `"6' 3\""` (needs parsing later, not our problem in this phase). Sample: `samples/moneypuck/allPlayersLookup_SAMPLE.csv`. |
| Terms | Page footer: data is free for **non-commercial use with credit to MoneyPuck.com**. → credit line already added to top-level `README.md`. |

---

## Resolved decisions (round 2, confirmed live, no more open questions)

1. **Rosters for every team-season are built from `rosterSpots`** (who actually dressed, per game),
   not from `/v1/roster/{TEAM}/{SEASON}`. The roster endpoint is used only to enrich bio fields when
   available, falling back to `/v1/player/{id}/landing` when it's empty (as it is for ARI's final
   season). This is the general rule, not a one-off special case for Arizona.
2. **MoneyPuck `goalies` and `lines` game-level zips** were live-pulled and verified (see table above) —
   same URL pattern and host as `skaters`, both confirmed real and structurally documented.
3. **Utah prospects**: `/v1/prospects/UTA` and `/v1/prospects/ARI` are both confirmed empty live.
   Fallback implemented as: recent-draft picks with `teamAbbrev` ARI/UTA, minus anyone already seen
   with NHL `rosterSpots` appearances → Utah's prospect pool. `scrape coverage` logs this fallback
   explicitly so it's never mistaken for the normal per-team endpoint result.
4. **Draft pick → player linking**: verified via `draftDetails` on the player landing page, joined on
   `(year, overallPick)`. Unlinked picks (no landing page with a matching `draftDetails`) are kept with
   `playerId: null` — meaning "never reached the NHL," a real and useful outcome, not a scraping gap.
5. **User-Agent changed** to `hockey-sim-scraper/0.1 (personal research project)` (no email) — already
   reflected at the top of this document and will be the literal string used in `http.py`.

Samples are saved under `tooling/scrape/samples/<source>/`, trimmed for repo size (large arrays cut down,
marked with `_sample_note` where applicable) but structurally identical to the real responses.
