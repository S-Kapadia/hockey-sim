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
            position_code, country_code, player_id
        FROM draft_picks
        WHERE (position_code != 'G' AND draft_year IN {skater_years})
           OR (position_code = 'G' AND draft_year IN {goalie_years})
    """).fetchall()
    out = []
    for draft_year, rnd, overall, team_abbrev, first, last, position, country, player_id in rows:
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
            "team": config.current_franchise(team_abbrev),
        })
    return out


def _dedupe_key(p: dict) -> tuple:
    if p["player_id"]:
        return ("id", p["player_id"])
    return ("name", (p.get("first_name") or "").strip().lower(), (p.get("last_name") or "").strip().lower())


def build_pools(con) -> dict[str, list[dict]]:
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

    return {team: list(entries.values()) for team, entries in pools.items()}


def compute_all() -> dict:
    con = open_con(["draft_picks", "player_game_stats", "goalie_game_stats", "rosters"])
    pools = build_pools(con)
    con.close()

    sizes = {team: len(p) for team, p in pools.items()}
    out_of_range = {team: n for team, n in sizes.items() if not (TARGET_MIN <= n <= TARGET_MAX)}
    n_goalies_total = sum(1 for p in pools.values() for e in p if e["position"] == "G")
    n_skaters_total = sum(1 for p in pools.values() for e in p if e["position"] != "G")
    source_counts = {"draft_pick": 0, "endpoint": 0, "both": 0}
    for p in pools.values():
        for e in p:
            source_counts[e["source"]] += 1

    return {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "season": CURRENT_SEASON,
        "draft_years_skaters": config.PROSPECT_DRAFT_YEARS_SKATERS,
        "draft_years_goalies": config.PROSPECT_DRAFT_YEARS_GOALIES,
        "target_pool_size_range": [TARGET_MIN, TARGET_MAX],
        "n_teams": len(pools),
        "n_skaters_total": n_skaters_total,
        "n_goalies_total": n_goalies_total,
        "source_counts": source_counts,
        "pool_sizes": sizes,
        "teams_outside_target_range": out_of_range,
        "pools": pools,
    }


def write_json(data: dict) -> None:
    out = config.PARAMS_DIR / "prospect_pools_2026-27.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    with open(out, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2, default=str)


def write_report(data: dict) -> None:
    lines = [
        "# D2d prospect pools report (2026-27)",
        "",
        f"Generated {data['generated_at']}. Season: {data['season']}.",
        f"Draft years used: skaters {data['draft_years_skaters'][0]}-{data['draft_years_skaters'][-1]}, "
        f"goalies {data['draft_years_goalies'][0]}-{data['draft_years_goalies'][-1]}.",
        f"Target pool size per 05: roughly {data['target_pool_size_range'][0]}-{data['target_pool_size_range'][1]} "
        "(pool hard limit is 30; this is a sanity target, not the hard cap).",
        "",
        f"Totals: {data['n_skaters_total']} skater prospects, {data['n_goalies_total']} goalie prospects "
        f"across {data['n_teams']} teams.",
        f"Source mix: {data['source_counts']['draft_pick']} draft-pick only, "
        f"{data['source_counts']['endpoint']} endpoint only, {data['source_counts']['both']} found in both "
        "(the live `/v1/prospects` endpoint and a recent draft pick agree).",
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
        f"**Finding: {n_over}/{data['n_teams']} teams run over the 15-30 target, {n_under} run under.**",
        "The draft-pick source has no signing-status signal -- `draft_picks` only knows a pick was made",
        "and (via the landing-page join) whether that player ever reached the NHL, not whether a team",
        "still actively considers a late-round pick from 4-5 years ago part of its system. A 5-year skater",
        "window times 7 rounds is, before any exclusion, already ~35 picks/team league-wide, which is why",
        "most teams land in the 30s-40s rather than 15-30: the real-world gap between \"drafted and technically",
        "still has rights held\" and \"an active prospect a GM tracks\" isn't something this data can see.",
        "Narrowing the draft-year window would shrink every pool uniformly rather than fix this -- a real fix",
        "needs a signal this data doesn't have (e.g. whether the player ever signed an ELC, or is still with",
        "an affiliated junior/college/AHL club), not a different cutoff year.",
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
    out.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> None:
    data = compute_all()
    write_json(data)
    write_report(data)
    print(f"prospect_pools: {data['n_teams']} teams, {data['n_skaters_total']} skaters + "
          f"{data['n_goalies_total']} goalies, wrote params/fitted/prospect_pools_2026-27.json "
          "and docs/reports/d2d-prospect-pools.md")


if __name__ == "__main__":
    main()
