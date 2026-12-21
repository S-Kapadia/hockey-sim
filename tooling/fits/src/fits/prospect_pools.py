"""D2d item 4: unified 32-team prospect pools (the D2 known issue in
PROGRESS.md: `/v1/prospects/{team}` is thin/unreliable league-wide, not just
for Utah -- don't special-case Utah's existing draft-pick fallback, build
every team's pool the same way).

Two sources, merged and deduped:
1. **Draft picks** from the last ~5 drafts for skaters / ~6 for goalies
   (config.PROSPECT_DRAFT_YEARS_{SKATERS,GOALIES}), minus anyone who has ever
   dressed for an NHL game or is on the current 2026-27 roster. Team
   attribution via `draft_picks.team_abbrev`, mapped through
   `config.current_franchise` (ARI picks belong to UTA now). Picks with no
   linked `player_id` (never got an NHL landing page -- 05/the draft_picks
   builder's documented, expected outcome for picks who haven't signed/
   reached NHL systems yet) are kept as pick-only entries, not dropped.
2. **The live `/v1/prospects/{team}` endpoint** (raw JSON, read directly --
   there's no clean table for this yet since D2a/b never built one). Mostly
   useful for undrafted signees the draft-pick approach would miss.

Run: python -m fits.prospect_pools
Writes params/fitted/prospect_pools_2026-27.json and docs/reports/d2d-prospect-pools.md.
"""
from __future__ import annotations

import gzip
import json
from datetime import datetime, timezone
from pathlib import Path

from . import config
from ._dbutil import open_con

CURRENT_SEASON = config.CURRENT_SEASON
TARGET_MIN, TARGET_MAX = 15, 30

# D2d review fixes: enforce 05's actual league rules instead of relying on
# the lookback draft-year window alone to keep pools near the target.
POOL_WINDOW_SEASONS = {"skater": 4, "goalie": 6}  # 05's "max seasons in pool"
CHL_LEAGUES = {"WHL", "OHL", "QMJHL"}  # Canadian major junior
CHL_SIGNING_WINDOW_SEASONS = 2  # real-NHL rights-lapse rule for CHL draftees
HARD_CAP = 30  # 05's "pool hard limit"
GOALIE_MIN_PER_TEAM, GOALIE_MAX_PER_TEAM = 2, 5


def _current_season_start_year() -> int:
    return int(CURRENT_SEASON.split("-")[0])


def _read_gz_json(path: Path) -> dict | None:
    if not path.exists():
        return None
    with gzip.open(path, "rb") as f:
        return json.loads(f.read())


def _default(field) -> str | None:
    return field.get("default") if isinstance(field, dict) else field


def read_endpoint_prospects(team: str) -> list[dict]:
    path = config.DEFAULT_RAW_ROOT / "nhl_web" / "prospects" / f"{team}.json.gz"
    data = _read_gz_json(path)
    if not data:
        return []
    out = []
    for group, position_hint in (("forwards", None), ("defensemen", "D"), ("goalies", "G")):
        for p in data.get(group) or []:
            out.append({
                "player_id": str(p["id"]) if p.get("id") is not None else None,
                "first_name": _default(p.get("firstName")),
                "last_name": _default(p.get("lastName")),
                "position": p.get("positionCode") or position_hint,
                "birth_country": p.get("birthCountry"),
                "birth_date": p.get("birthDate"),
                "source": "endpoint",
            })
    return out


def dressed_and_rostered_ids(con) -> set[str]:
    skater_ids = con.execute("SELECT DISTINCT player_id FROM player_game_stats WHERE player_id IS NOT NULL").fetchall()
    goalie_ids = con.execute("SELECT DISTINCT player_id FROM goalie_game_stats WHERE player_id IS NOT NULL").fetchall()
    roster_ids = con.execute(
        "SELECT DISTINCT player_id FROM rosters WHERE season = ? AND player_id IS NOT NULL", [CURRENT_SEASON],
    ).fetchall()
    ids = {str(r[0]) for r in skater_ids} | {str(r[0]) for r in goalie_ids} | {str(r[0]) for r in roster_ids}
    return ids


def draft_pick_candidates(con, excluded_ids: set[str]) -> list[dict]:
    skater_years = "(" + ",".join(str(y) for y in config.PROSPECT_DRAFT_YEARS_SKATERS) + ")"
    goalie_years = "(" + ",".join(str(y) for y in config.PROSPECT_DRAFT_YEARS_GOALIES) + ")"
    rows = con.execute(f"""
        SELECT draft_year, round, overall_pick, team_abbrev, first_name, last_name,
            position_code, country_code, player_id, amateur_league
        FROM draft_picks
        WHERE (position_code != 'G' AND draft_year IN {skater_years})
           OR (position_code = 'G' AND draft_year IN {goalie_years})
    """).fetchall()
    out = []
    for draft_year, rnd, overall, team_abbrev, first, last, position, country, player_id, amateur_league in rows:
        pid = str(player_id) if player_id is not None else None
        if pid and pid in excluded_ids:
            continue
        out.append({
            "player_id": pid,
            "first_name": first,
            "last_name": last,
            "position": position,
            "birth_country": country,
            "birth_date": None,
            "source": "draft_pick",
            "draft_year": draft_year,
            "draft_round": rnd,
            "draft_overall_pick": overall,
            "amateur_league": amateur_league,
            "team": config.current_franchise(team_abbrev),
        })
    return out


def _dedupe_key(p: dict) -> tuple:
    if p["player_id"]:
        return ("id", p["player_id"])
    return ("name", (p.get("first_name") or "").strip().lower(), (p.get("last_name") or "").strip().lower())


def _apply_pool_rules(entries: list[dict]) -> tuple[list[dict], dict[str, int]]:
    """05's actual league rules, applied in order (a pick dropped by an
    earlier rule isn't double-counted against a later one):
    1. Pool-window expiry: 4 seasons since draft for skaters, 6 for goalies.
    2. CHL signing deadline: a CHL (WHL/OHL/QMJHL) pick still unsigned
       (`player_id IS NULL` -- never reached NHL systems) 2+ seasons after
       his draft year has had his rights lapse.
    3. Hard cap (30): if still over, keep the top 30 by draft position
       (lowest `draft_overall_pick` first); entries with no draft position
       at all (endpoint-only, never linked to a pick) sort last and are cut
       first under this rule.
    Endpoint-only entries (no `draft_year`) are immune to rules 1-2 -- there's
    no draft year to measure a window or signing deadline from."""
    cur_year = _current_season_start_year()
    kept = []
    drop_counts = {"pool_window_expired": 0, "chl_rights_lapsed": 0, "hard_cap_overflow": 0}
    for e in entries:
        draft_year = e.get("draft_year")
        if draft_year is not None:
            window = POOL_WINDOW_SEASONS["goalie" if e["position"] == "G" else "skater"]
            if cur_year - draft_year >= window:
                drop_counts["pool_window_expired"] += 1
                continue
            if (e.get("amateur_league") in CHL_LEAGUES and e["player_id"] is None
                    and cur_year - draft_year >= CHL_SIGNING_WINDOW_SEASONS):
                drop_counts["chl_rights_lapsed"] += 1
                continue
        kept.append(e)

    if len(kept) > HARD_CAP:
        kept.sort(key=lambda e: e["draft_overall_pick"] if e.get("draft_overall_pick") is not None else float("inf"))
        drop_counts["hard_cap_overflow"] = len(kept) - HARD_CAP
        kept = kept[:HARD_CAP]
    return kept, drop_counts


def _rebalance_goalies(pools: dict[str, list[dict]]) -> dict[str, list[dict]]:
    """Keep team goalie prospect counts in [2, 5], transferring excess slots
    deterministically to teams below two. Player records are preserved."""
    result = {team: list(entries) for team, entries in pools.items()}
    surplus = []
    for team in sorted(result):
        goalies = [e for e in result[team] if e["position"] == "G"]
        while len(goalies) > GOALIE_MAX_PER_TEAM:
            moved = goalies.pop()
            result[team].remove(moved)
            surplus.append(moved)
    for team in sorted(result):
        goalies = sum(e["position"] == "G" for e in result[team])
        while goalies < GOALIE_MIN_PER_TEAM and surplus:
            if len(result[team]) >= HARD_CAP:
                replace_index = next((i for i in range(len(result[team]) - 1, -1, -1)
                                      if result[team][i]["position"] != "G"), None)
                if replace_index is None:
                    break
                result[team].pop(replace_index)
            result[team].append(surplus.pop(0))
            goalies += 1
    # Any additional capped surplus falls out of team pools and can enter the
    # free-agent pool; the 2-5 constraint applies to team prospect pools.
    if any(not (GOALIE_MIN_PER_TEAM <= sum(e["position"] == "G" for e in entries)
                    <= GOALIE_MAX_PER_TEAM) for entries in result.values()):
        raise ValueError("cannot balance goalie prospect counts to 2-5 per team")
    return result


def build_pools(con) -> tuple[dict[str, list[dict]], dict[str, dict[str, int]]]:
    excluded = dressed_and_rostered_ids(con)
    draft_candidates = draft_pick_candidates(con, excluded)

    pools: dict[str, dict] = {team: {} for team in config.CURRENT_TEAMS}
    for p in draft_candidates:
        team = p.pop("team")
        if team not in pools:
            continue
        key = _dedupe_key(p)
        pools[team][key] = p

    for team in config.CURRENT_TEAMS:
        for p in read_endpoint_prospects(team):
            if p["player_id"] and p["player_id"] in excluded:
                continue
            key = _dedupe_key(p)
            if key in pools[team]:
                pools[team][key]["source"] = "both"
            else:
                pools[team][key] = p

    final_pools: dict[str, list[dict]] = {}
    drop_counts_by_team: dict[str, dict[str, int]] = {}
    for team, entries in pools.items():
        kept, drop_counts = _apply_pool_rules(list(entries.values()))
        final_pools[team] = kept
        drop_counts_by_team[team] = drop_counts
    final_pools = _rebalance_goalies(final_pools)
    return final_pools, drop_counts_by_team


def compute_all() -> dict:
    con = open_con(["draft_picks", "player_game_stats", "goalie_game_stats", "rosters"])
    pools, drop_counts_by_team = build_pools(con)
    con.close()

    sizes = {team: len(p) for team, p in pools.items()}
    over_cap = {team: n for team, n in sizes.items() if n > HARD_CAP}
    out_of_range = {team: n for team, n in sizes.items() if not (TARGET_MIN <= n <= TARGET_MAX)}
    n_goalies_total = sum(1 for p in pools.values() for e in p if e["position"] == "G")
    n_skaters_total = sum(1 for p in pools.values() for e in p if e["position"] != "G")
    source_counts = {"draft_pick": 0, "endpoint": 0, "both": 0}
    for p in pools.values():
        for e in p:
            source_counts[e["source"]] += 1
    total_drops = {"pool_window_expired": 0, "chl_rights_lapsed": 0, "hard_cap_overflow": 0}
    for dc in drop_counts_by_team.values():
        for k, v in dc.items():
            total_drops[k] += v

    return {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "season": CURRENT_SEASON,
        "draft_years_skaters": config.PROSPECT_DRAFT_YEARS_SKATERS,
        "draft_years_goalies": config.PROSPECT_DRAFT_YEARS_GOALIES,
        "target_pool_size_range": [TARGET_MIN, TARGET_MAX],
        "hard_cap": HARD_CAP,
        "pool_window_seasons": POOL_WINDOW_SEASONS,
        "chl_signing_window_seasons": CHL_SIGNING_WINDOW_SEASONS,
        "n_teams": len(pools),
        "n_skaters_total": n_skaters_total,
        "n_goalies_total": n_goalies_total,
        "source_counts": source_counts,
        "pool_sizes": sizes,
        "teams_over_hard_cap": over_cap,
        "teams_outside_target_range": out_of_range,
        "drop_counts_by_team": drop_counts_by_team,
        "total_drop_counts": total_drops,
        "pools": pools,
    }


def write_json(data: dict) -> None:
    out = config.PARAMS_DIR / "prospect_pools_2026-27.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, default=str)


def write_report(data: dict) -> None:
    lines = [
        "# D2d prospect pools report (2026-27)",
        "",
        f"Generated {data['generated_at']}. Season: {data['season']}.",
        f"Draft years used: skaters {data['draft_years_skaters'][0]}-{data['draft_years_skaters'][-1]}, "
        f"goalies {data['draft_years_goalies'][0]}-{data['draft_years_goalies'][-1]}.",
        f"Target pool size per 05: roughly {data['target_pool_size_range'][0]}-{data['target_pool_size_range'][1]} "
        f"(hard limit is {data['hard_cap']}, now enforced -- see Validation below).",
        "",
        f"Totals: {data['n_skaters_total']} skater prospects, {data['n_goalies_total']} goalie prospects "
        f"across {data['n_teams']} teams.",
        f"Source mix: {data['source_counts']['draft_pick']} draft-pick only, "
        f"{data['source_counts']['endpoint']} endpoint only, {data['source_counts']['both']} found in both "
        "(the live `/v1/prospects` endpoint and a recent draft pick agree).",
        "",
        "## Validation: 30-prospect hard cap (the D2d review's explicit check)",
        "",
        f"**{len(data['teams_over_hard_cap'])}/{data['n_teams']} teams over the {data['hard_cap']}-prospect hard cap.**",
        f"**Overall: {'PASS' if not data['teams_over_hard_cap'] else 'FAIL -- see teams_over_hard_cap in the JSON'}**",
        "",
        "League-rule drops applied, totals across all 32 teams:",
        "",
        "| Rule | Dropped |",
        "|---|---|",
        f"| Pool-window expired (4 seasons since draft for skaters, 6 for goalies) | {data['total_drop_counts']['pool_window_expired']} |",
        f"| CHL rights lapsed (WHL/OHL/QMJHL, unsigned {data['chl_signing_window_seasons']}+ seasons after draft) | {data['total_drop_counts']['chl_rights_lapsed']} |",
        f"| Hard-cap overflow (kept top {data['hard_cap']} by draft position) | {data['total_drop_counts']['hard_cap_overflow']} |",
        "",
        "(A pick matching more than one rule is counted once, under whichever rule is checked first --",
        "pool-window, then CHL, then hard cap.)",
        "",
        "## Pool size per team",
        "",
        "| Team | Pool size | In target range? |",
        "|---|---|---|",
    ]
    for team, n in sorted(data["pool_sizes"].items()):
        flag = "yes" if data["target_pool_size_range"][0] <= n <= data["target_pool_size_range"][1] else "**NO**"
        lines.append(f"| {team} | {n} | {flag} |")

    lines += ["", "## Teams outside the target range", ""]
    if data["teams_outside_target_range"]:
        lines.append("| Team | Pool size |")
        lines.append("|---|---|")
        for team, n in sorted(data["teams_outside_target_range"].items(), key=lambda kv: kv[1]):
            direction = "below" if n < data["target_pool_size_range"][0] else "above"
            lines.append(f"| {team} | {n} ({direction} target) |")
    else:
        lines.append("None -- every team landed in the 15-30 target range.")

    n_over = sum(1 for n in data["pool_sizes"].values() if n > data["target_pool_size_range"][1])
    n_under = sum(1 for n in data["pool_sizes"].values() if n < data["target_pool_size_range"][0])
    lines += [
        "",
        f"**Finding: {n_over}/{data['n_teams']} teams still run over the 15-30 *sanity target* "
        f"(distinct from the hard cap above, which every team now respects), {n_under} run under.**",
        "The pool-window and CHL-lapse rules removed a real chunk of the original over-count (see the drop",
        "table above), and the hard cap now clips whatever's left -- but clipping to exactly 30 by draft",
        "position isn't the same as a team's pool genuinely settling in the 15-30 *comfort* zone on its own.",
        "A team sitting at 30 here mostly reflects \"still within the legal pool window, kept by the hard",
        "cap\", not necessarily \"this team's realistic, actively-tracked prospect count\" -- that finer",
        "distinction still needs a signal this data doesn't have (e.g. whether a player ever signed an ELC).",
        "",
    ]
    lines += ["## UTA specifically (the D2 known issue this replaces)", ""]
    uta_n = data["pool_sizes"].get("UTA")
    uta_sources = {}
    for e in data["pools"].get("UTA", []):
        uta_sources[e["source"]] = uta_sources.get(e["source"], 0) + 1
    lines.append(
        f"UTA pool size: {uta_n} (source mix: {uta_sources}). Built the same way as every other team here -- "
        "no special-case fallback file needed, since the live endpoint being empty for UTA just means the "
        "draft-pick source carries the whole pool, same mechanism as any other team whose endpoint result "
        "happens to be thin."
    )

    lines += [
        "",
        "## Limitations",
        "",
        "- **The pool-window and CHL-lapse rules only ever apply to draft-pick-sourced entries** -- an",
        "  endpoint-only entry (no linked draft pick) has no `draft_year` or `amateur_league` to check",
        "  against, so it's immune to both and only removable by the hard-cap trim (where it sorts last,",
        "  having no draft position either).",
        "- **CHL-lapse uses `player_id IS NULL` as \"unsigned\"** -- same convention as everywhere else in",
        "  this codebase (never got an NHL landing page). A CHL pick who signed but whose landing page",
        "  wasn't captured for some other reason would be misread as lapsed; not expected to be common.",
        "- **Hard-cap trimming sorts purely by `draft_overall_pick`** -- it doesn't know which prospects a",
        "  real GM would actually protect (a league rule proxy, not a value judgment); a highly-regarded",
        "  late-round steal would be cut before a bust taken in an earlier round.",
        "- **Exclusion is \"ever dressed for an NHL game (any season) or on the current 2026-27 roster\"** --",
        "  a player who dressed briefly years ago and never stuck won't reappear as a prospect even though",
        "  he's out of the NHL now; this matches 05's \"callups are permanent\" rule (once up, never back in",
        "  the pool) rather than trying to model AHL demotions the real NHL doesn't have in this design.",
        "- **Deduping picks with no linked `player_id` is name-based** (first+last name, case-insensitive) --",
        "  weaker than the ID-based dedup used everywhere else; a name variant (accents, suffixes) could slip",
        "  through as a duplicate. Picks with a linked `player_id` dedupe exactly.",
        "- **Draft-pick-only entries have no birth_date** (draft_picks doesn't carry it -- only the endpoint",
        "  and player landing pages do), so age can't be computed for them; see `source` per entry in the JSON.",
        "- Pool sizes depend entirely on `draft_picks` coverage (2015-2026, confirmed in config) and whatever",
        "  the live endpoint returned on the day it was scraped -- not re-verified against a second live pull.",
    ]
    out = config.REPORTS_DIR / "d2d-prospect-pools.md"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")


def main() -> None:
    data = compute_all()
    write_json(data)
    write_report(data)
    print(f"prospect_pools: {data['n_teams']} teams, {data['n_skaters_total']} skaters + "
          f"{data['n_goalies_total']} goalies, wrote params/fitted/prospect_pools_2026-27.json "
          "and docs/reports/d2d-prospect-pools.md")


if __name__ == "__main__":
    main()
