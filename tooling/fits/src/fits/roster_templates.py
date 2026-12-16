"""D2d item 3: 2026-27 roster templates for 01's Year 1 slot-matching -- per
real team, each roster slot's position, age, a quality-tier *proxy*, and an
archetype blend (from archetypes.py's current-season assignments).

**Cap-hit proxy: not available.** No contracts data source has been scraped
yet (11/13's open "[D] Contracts data source" item) -- this is reported as
`null` with an explicit note, not guessed.

**Quality tier proxy, not real OVR.** OVR itself is E2/D3 work (composite and
OVR weights aren't fit yet). This computes a simple percentile rank within
each player's position group from a production index (points/60 + on-ice
Corsi% for skaters, GSAx/60 for goalies), using the most recent season with
a real sample (2026-27 if the player already has >=5 GP this season, else
2025-26). The percentile is then bucketed onto 02's tier *names* loosely by
their approximate population share, purely so a human reviewer has a
familiar label to sanity-check against -- it is not a fitted OVR model.

Run: python -m fits.roster_templates
Writes params/fitted/roster_templates_2026-27.json and docs/reports/d2d-roster-templates.md.
"""
from __future__ import annotations

import json
from datetime import date, datetime, timezone

from . import config
from ._dbutil import open_con

CURRENT_SEASON = config.CURRENT_SEASON
AGE_REFERENCE_DATE = date(2026, 10, 1)  # approx 2026-27 season start

# Cumulative-from-top percentile cutoffs, loosely matching 02's stated tier
# proportions (skaters: 0.5/2/3/10/15/20/10/10/30; goalies similar spirit).
SKATER_TIER_CUTOFFS = [
    (99.5, "Generational"), (97.5, "Elite"), (94.5, "Star"), (84.5, "Top-line"),
    (69.5, "Middle-six"), (49.5, "Depth"), (39.5, "Fringe"), (29.5, "Tweener"),
    (0.0, "AHL and junior"),
]
GOALIE_TIER_CUTOFFS = [
    (99.0, "Generational"), (93.0, "Elite"), (80.0, "Established No. 1"), (60.0, "Tandem / average starter"),
    (40.0, "Quality backup"), (25.0, "Backup"), (10.0, "Fringe NHL / AHL starter"), (0.0, "AHL and junior depth"),
]

SKATER_PRODUCTION_SQL = """
    WITH candidates AS (
        SELECT playerId, season, position, games_played, icetime,
            I_F_points, onIce_corsiPercentage,
            CASE WHEN season = ? AND games_played >= 5 THEN 0
                 WHEN season = ? THEN 1 ELSE 2 END AS priority,
            ROW_NUMBER() OVER (
                PARTITION BY playerId
                ORDER BY (CASE WHEN season = ? AND games_played >= 5 THEN 0
                               WHEN season = ? THEN 1 ELSE 2 END), games_played DESC
            ) AS rn
        FROM moneypuck_seasonsummary_skaters
        WHERE situation = 'all' AND season IN (?, ?) AND games_played >= 3 AND position != 'G'
    )
    SELECT playerId, season, position, games_played, icetime, I_F_points, onIce_corsiPercentage
    FROM candidates WHERE rn = 1
"""
GOALIE_PRODUCTION_SQL = """
    WITH candidates AS (
        SELECT playerId, season, games_played, icetime, xGoals, goals,
            ROW_NUMBER() OVER (
                PARTITION BY playerId
                ORDER BY (CASE WHEN season = ? AND games_played >= 3 THEN 0
                               WHEN season = ? THEN 1 ELSE 2 END), games_played DESC
            ) AS rn
        FROM moneypuck_seasonsummary_goalies
        WHERE situation = 'all' AND season IN (?, ?) AND games_played >= 2
    )
    SELECT playerId, season, games_played, icetime, xGoals, goals
    FROM candidates WHERE rn = 1
"""


def _percentile_rank(values: list[float]) -> list[float]:
    """Percentile (0-100, higher = better) of each value within `values`,
    via simple rank / n -- ties share the average rank position."""
    n = len(values)
    order = sorted(range(n), key=lambda i: values[i])
    pct = [0.0] * n
    i = 0
    while i < n:
        j = i
        while j + 1 < n and values[order[j + 1]] == values[order[i]]:
            j += 1
        avg_rank = (i + j) / 2.0
        for k in range(i, j + 1):
            pct[order[k]] = round((avg_rank + 1) / n * 100, 2)
        i = j + 1
    return pct


def _tier_for_percentile(pct: float, cutoffs: list[tuple[float, str]]) -> str:
    for cutoff, label in cutoffs:
        if pct >= cutoff:
            return label
    return cutoffs[-1][1]


def _zscore(values: list[float]) -> list[float]:
    n = len(values)
    mean = sum(values) / n
    var = sum((v - mean) ** 2 for v in values) / n
    std = var ** 0.5 or 1.0
    return [(v - mean) / std for v in values]


LOW_TIERS_SKATER = {"Fringe", "Tweener", "AHL and junior"}
LOW_TIERS_GOALIE = {"Backup", "Fringe NHL / AHL starter", "AHL and junior depth"}
HIGH_WORKLOAD_GP_FRACTION_SKATER = 55 / 84  # ~2/3 of a full season
HIGH_WORKLOAD_GP_FRACTION_GOALIE = 30 / 82


def _workload_threshold(rows: list[tuple], season_idx: int, games_idx: int, fraction: float) -> dict[str, float]:
    """Per-season games-played threshold for the workload flag below --
    2026-27 is still partial, so a fixed full-season games count (e.g. >=55)
    can never fire for anyone evaluated on this season's data. Scale the
    threshold by the same fraction of whatever the *furthest-along* player in
    that season has actually played, so a partial season gets a proportional
    bar instead of an unreachable one."""
    max_gp: dict[str, int] = {}
    for r in rows:
        season, gp = r[season_idx], r[games_idx]
        max_gp[season] = max(max_gp.get(season, 0), gp)
    return {season: gp * fraction for season, gp in max_gp.items()}


def build_quality_proxies(con) -> dict[str, dict]:
    """Returns {player_id: {"percentile", "tier_proxy", "production_season",
    "games_played", "likely_undervalued_role_player"}}. The last flag catches
    this proxy's main known bias: it's offense/possession-weighted (points/60
    + Corsi% for skaters), so shutdown D, matchup centers and faceoff/PK
    specialists who played heavy real minutes can still fall into the bottom
    tiers -- a high games-played count despite a low tier is itself strong
    evidence the player is a real NHL regular by role, not fringe talent."""
    skater_rows = con.execute(
        SKATER_PRODUCTION_SQL,
        [CURRENT_SEASON, config.SEASONS[-1], CURRENT_SEASON, config.SEASONS[-1], CURRENT_SEASON, config.SEASONS[-1]],
    ).fetchall()
    skater_thresholds = _workload_threshold(skater_rows, 1, 3, HIGH_WORKLOAD_GP_FRACTION_SKATER)
    out: dict[str, dict] = {}
    for pos_group, positions in (("F", ("C", "L", "R")), ("D", ("D",))):
        group_rows = [r for r in skater_rows if r[2] in positions]
        if not group_rows:
            continue
        points60 = [r[5] / r[4] * 3600 if r[4] else 0.0 for r in group_rows]
        corsi = [r[6] if r[6] is not None else 0.0 for r in group_rows]
        idx = [
            (a + b) / 2.0
            for a, b in zip(_zscore(points60), _zscore(corsi))
        ]
        pct = _percentile_rank(idx)
        for r, p in zip(group_rows, pct):
            tier = _tier_for_percentile(p, SKATER_TIER_CUTOFFS)
            out[str(r[0])] = {
                "percentile": p, "tier_proxy": tier, "production_season": r[1], "games_played": r[3],
                "likely_undervalued_role_player": tier in LOW_TIERS_SKATER and r[3] >= skater_thresholds[r[1]],
            }

    goalie_rows = con.execute(
        GOALIE_PRODUCTION_SQL, [CURRENT_SEASON, config.SEASONS[-1], CURRENT_SEASON, config.SEASONS[-1]],
    ).fetchall()
    if goalie_rows:
        goalie_thresholds = _workload_threshold(goalie_rows, 1, 2, HIGH_WORKLOAD_GP_FRACTION_GOALIE)
        gsax60 = [(r[4] - r[5]) / r[3] * 3600 if r[3] else 0.0 for r in goalie_rows]
        pct = _percentile_rank(gsax60)
        for r, p in zip(goalie_rows, pct):
            tier = _tier_for_percentile(p, GOALIE_TIER_CUTOFFS)
            out[str(r[0])] = {
                "percentile": p, "tier_proxy": tier, "production_season": r[1], "games_played": r[2],
                "likely_undervalued_role_player": tier in LOW_TIERS_GOALIE and r[2] >= goalie_thresholds[r[1]],
            }
    return out


def _age(birth_date: str | None) -> float | None:
    if not birth_date:
        return None
    y, m, d = (int(x) for x in str(birth_date)[:10].split("-"))
    years = AGE_REFERENCE_DATE.year - y
    if (AGE_REFERENCE_DATE.month, AGE_REFERENCE_DATE.day) < (m, d):
        years -= 1
    return years


def build_archetype_lookup() -> dict[str, dict]:
    path = config.PARAMS_DIR / "archetype_clusters.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    lookup: dict[str, dict] = {}
    for group in ("forwards", "defense", "goalies"):
        lookup.update(data[group]["current_season_player_assignments"])
    return lookup


def compute_all() -> dict:
    con = open_con(["rosters", "players", "moneypuck_seasonsummary_skaters", "moneypuck_seasonsummary_goalies"])
    quality = build_quality_proxies(con)
    archetypes = build_archetype_lookup()

    roster_rows = con.execute(
        "SELECT team, player_id, position_code, first_name, last_name FROM rosters WHERE season = ?",
        [CURRENT_SEASON],
    ).fetchall()
    bio_rows = con.execute("SELECT player_id, birth_date FROM players").fetchall()
    birth_by_id = {str(pid): bd for pid, bd in bio_rows}

    teams: dict[str, list[dict]] = {}
    n_no_quality, n_no_archetype = 0, 0
    for team, player_id, position_code, first, last in roster_rows:
        pid = str(player_id)
        q = quality.get(pid)
        a = archetypes.get(pid)
        if q is None:
            n_no_quality += 1
        if a is None:
            n_no_archetype += 1
        teams.setdefault(team, []).append({
            "player_id": pid,
            "name": f"{first} {last}",
            "position": position_code,
            "age": _age(birth_by_id.get(pid)),
            "quality_tier_proxy": q,
            "archetype_blend": a,
            "cap_hit_proxy": None,
        })
    con.close()

    for team in teams:
        teams[team].sort(key=lambda r: (r["position"] or "", -(r["quality_tier_proxy"]["percentile"] if r["quality_tier_proxy"] else -1)))

    return {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "season": CURRENT_SEASON,
        "age_reference_date": AGE_REFERENCE_DATE.isoformat(),
        "cap_hit_proxy_note": "not available -- no contracts data source scraped yet (11/13 open item)",
        "quality_tier_proxy_note": "percentile rank within position group from a simple production index "
                                    "(points/60 + on-ice Corsi% for skaters, GSAx/60 for goalies); NOT a fitted OVR",
        "n_teams": len(teams),
        "n_players_total": sum(len(v) for v in teams.values()),
        "n_players_missing_quality_proxy": n_no_quality,
        "n_players_missing_archetype_blend": n_no_archetype,
        "teams": teams,
    }


def write_json(data: dict) -> None:
    out = config.PARAMS_DIR / "roster_templates_2026-27.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    with open(out, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2, default=str)


def write_report(data: dict) -> None:
    lines = [
        "# D2d roster templates report (2026-27)",
        "",
        f"Generated {data['generated_at']}. Season: {data['season']}. {data['n_teams']} teams, "
        f"{data['n_players_total']} rostered players.",
        "",
        f"**Cap-hit proxy:** {data['cap_hit_proxy_note']}.",
        f"**Quality tier proxy:** {data['quality_tier_proxy_note']}.",
        "",
        f"Missing a quality-tier proxy (no 2026-27 or 2025-26 production row -- usually a brand-new "
        f"player with no prior NHL season): {data['n_players_missing_quality_proxy']}/{data['n_players_total']}.",
        f"Missing an archetype blend (too few 2026-27 games to classify, see archetypes.py's current-season "
        f"floor): {data['n_players_missing_archetype_blend']}/{data['n_players_total']}.",
        "",
        "## Roster sizes by team",
        "",
        "| Team | Roster size |",
        "|---|---|",
    ]
    for team, roster in sorted(data["teams"].items()):
        lines.append(f"| {team} | {len(roster)} |")

    skater_tier_counts: dict[str, int] = {}
    goalie_tier_counts: dict[str, int] = {}
    for roster in data["teams"].values():
        for p in roster:
            if not p["quality_tier_proxy"]:
                continue
            t = p["quality_tier_proxy"]["tier_proxy"]
            bucket = goalie_tier_counts if p["position"] == "G" else skater_tier_counts
            bucket[t] = bucket.get(t, 0) + 1

    lines += ["", "## Quality-tier-proxy distribution (league-wide, skaters)", "", "| Tier proxy | Count |", "|---|---|"]
    for _, label in SKATER_TIER_CUTOFFS:
        if label in skater_tier_counts:
            lines.append(f"| {label} | {skater_tier_counts[label]} |")
    lines += ["", "## Quality-tier-proxy distribution (league-wide, goalies)", "", "| Tier proxy | Count |", "|---|---|"]
    for _, label in GOALIE_TIER_CUTOFFS:
        if label in goalie_tier_counts:
            lines.append(f"| {label} | {goalie_tier_counts[label]} |")

    flagged = [
        (team, p) for team, roster in sorted(data["teams"].items()) for p in roster
        if p["quality_tier_proxy"] and p["quality_tier_proxy"]["likely_undervalued_role_player"]
    ]
    lines += [
        "",
        "## Known bias: offense-weighted proxy undervalues defensive/role specialists",
        "",
        f"**Flag -- {len(flagged)} players** sit in a bottom quality-tier bucket despite playing roughly "
        f"the top 2/3 of games played (skaters) or top ~37% (goalies) among others in their own production",
        "season (scaled for 2026-27's partial season) -- heavy real-NHL minutes despite a low tier is itself evidence the tier is wrong for these",
        "players, not that they're fringe talent. The index (points/60 + Corsi% for skaters, GSAx/60",
        "for goalies) is offense/possession-weighted and has no proxy for matchup/shutdown defensive",
        "value, faceoffs, or PK specialization, so it systematically underrates those roles. Marked",
        "`likely_undervalued_role_player: true` in the JSON -- do not slot-match purely on tier_proxy",
        "for these players without a human look.",
        "",
        "| Team | Player | Pos | Tier proxy | Games played |",
        "|---|---|---|---|---|",
    ]
    for team, p in flagged[:25]:
        q = p["quality_tier_proxy"]
        lines.append(f"| {team} | {p['name']} | {p['position']} | {q['tier_proxy']} | {q['games_played']} |")
    if len(flagged) > 25:
        lines.append(f"| ... | ({len(flagged) - 25} more in the JSON) | | | |")

    lines += ["", "## Example team in full (sanity check) -- TOR", ""]
    tor = data["teams"].get("TOR", [])
    lines += ["| Player | Pos | Age | Tier proxy (percentile) | Archetype (dominant / secondary) |", "|---|---|---|---|---|"]
    for p in tor:
        q = p["quality_tier_proxy"]
        a = p["archetype_blend"]
        flag = " *(flagged -- see above)*" if q and q["likely_undervalued_role_player"] else ""
        q_s = f"{q['tier_proxy']} ({q['percentile']:.0f} pct, {q['production_season']}){flag}" if q else "n/a (no production row)"
        a_s = f"{a['dominant']} ({a['dominant_weight']:.0%}) / {a['secondary']} ({a['secondary_weight']:.0%})" if a else "n/a (unclassified)"
        lines.append(f"| {p['name']} | {p['position']} | {p['age']} | {q_s} | {a_s} |")

    lines += [
        "",
        "## Limitations",
        "",
        "- Rosters come straight from the `rosters` clean table for 2026-27 (built from the live",
        "  `/v1/roster` endpoint, per `reality`'s docstring) -- includes everyone currently rostered,",
        "  not a fixed 23-man active roster; NHL roster-size rules aren't applied here.",
        "- The quality-tier proxy is explicitly **not** an OVR model (02/03's composite and OVR weights",
        "  are still open, tagged D3) -- treat the tier label as a rough sanity-check bucket, not a",
        "  value judgment to slot-match on directly without review.",
        "- Full per-team, per-player detail (all 32 teams) is in the JSON; this report only prints one",
        "  team in full plus league-wide summaries.",
    ]
    out = config.REPORTS_DIR / "d2d-roster-templates.md"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> None:
    data = compute_all()
    write_json(data)
    write_report(data)
    print(f"roster_templates: {data['n_teams']} teams, {data['n_players_total']} players, wrote "
          "params/fitted/roster_templates_2026-27.json and docs/reports/d2d-roster-templates.md")


if __name__ == "__main__":
    main()
