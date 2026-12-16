"""D2d item 3: 2026-27 roster templates for 01's Year 1 slot-matching -- per
real team, each roster slot's position, age, a quality-tier *proxy*, and an
archetype blend (from archetypes.py's current-season assignments).

**Cap-hit proxy: not available.** No contracts data source has been scraped
yet (11/13's open "[D] Contracts data source" item) -- this is reported as
`null` with an explicit note, not guessed.

**Quality tier proxy, not real OVR.** OVR itself is E2/D3 work (composite and
OVR weights aren't fit yet). This computes a percentile rank within each
player's position group from a composite index (production, on-ice Corsi%,
on-ice xGA suppression, PK TOI share, and absolute 5v5 deployment -- see
`SKATER_INDEX_WEIGHTS` and `build_quality_proxies` for the defensive-value
fix this went through after D2d review), using whichever of {2026-27, last
3 completed seasons} the player has the most games played in -- not simply
the most recent season (an injury-shortened "most recent" season would
otherwise outrank a fuller, more representative one from a year earlier;
see the module's Tanev/Slavin validation case). The percentile is then
bucketed onto 02's tier *names* loosely by their approximate population
share, purely so a human reviewer has a familiar label to sanity-check
against -- it is not a fitted OVR model.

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

# Candidate season = whichever of {current, last 3 completed} a player has
# played the *most games in*, full stop -- not "prefer current season if it
# clears some bar". An earlier version special-cased current season and hit
# two failure modes on the same validation case: a small early-season sample
# either got judged on too little data (Tanev's 16 games) or, when it *did*
# clear an admission bar, still wasn't representative of the player's real
# level (Slavin's quiet 31-game start scored worse than his peak 81-game
# 2023-24). Picking by games_played alone sidesteps both: it naturally favors
# whichever season is actually the fullest, complete sample, current or not.
FALLBACK_SEASONS = config.SEASONS[-3:]
_CANDIDATE_SEASONS = [CURRENT_SEASON] + FALLBACK_SEASONS
_SEASON_PLACEHOLDERS = ", ".join("?" for _ in _CANDIDATE_SEASONS)

SKATER_CANDIDATE_SQL = f"""
    WITH candidates AS (
        SELECT playerId, season, position, team, games_played, icetime,
            ROW_NUMBER() OVER (
                PARTITION BY playerId ORDER BY games_played DESC, season DESC
            ) AS rn
        FROM moneypuck_seasonsummary_skaters
        WHERE situation = 'all' AND season IN ({_SEASON_PLACEHOLDERS}) AND games_played >= 3 AND position != 'G'
    )
    SELECT playerId, season, position, team, games_played, icetime
    FROM candidates WHERE rn = 1
"""
# Per chosen (playerId, season): the 'all', '5on5' and '4on5' rows, pivoted in
# Python -- TOI share by situation (PK = 4on5 icetime / all icetime) and
# suppression (on-ice xGA, measured at 5v5 to avoid special-teams distortion)
# both need a specific situation's row, not the 'all' blend used for points.
SKATER_SITUATION_SQL = """
    SELECT c.playerId, c.season, c.position, c.team, c.games_played, c.icetime AS icetime_all,
        s.situation, s.icetime AS sit_icetime, s.I_F_points, s.onIce_corsiPercentage, s.OnIce_A_xGoals
    FROM ({candidate_sql}) c
    JOIN moneypuck_seasonsummary_skaters s
      ON s.playerId = c.playerId AND s.season = c.season AND s.situation IN ('all', '5on5', '4on5')
""".format(candidate_sql=SKATER_CANDIDATE_SQL)
GOALIE_PRODUCTION_SQL = f"""
    WITH candidates AS (
        SELECT playerId, season, games_played, icetime, xGoals, goals,
            ROW_NUMBER() OVER (
                PARTITION BY playerId ORDER BY games_played DESC, season DESC
            ) AS rn
        FROM moneypuck_seasonsummary_goalies
        WHERE situation = 'all' AND season IN ({_SEASON_PLACEHOLDERS}) AND games_played >= 2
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
# "Top-line" is 02's tier whose stated typical role is "Top-6 forward / top-4
# D" -- the validation bar the D2d review asked for ("top-4 D tiers").
TOP4_OR_BETTER_TIERS = {"Top-line", "Star", "Elite", "Generational"}
LOW_TIERS_GOALIE = {"Backup", "Fringe NHL / AHL starter", "AHL and junior depth"}
HIGH_WORKLOAD_GP_FRACTION_SKATER = 55 / 84  # ~2/3 of a full season
HIGH_WORKLOAD_GP_FRACTION_GOALIE = 30 / 82

# Composite quality-index weights. D get much less weight on raw scoring
# production and much more on PK trust + 5v5 deployment share + on-ice
# suppression than forwards do -- this is what makes a shutdown D's real
# defensive value count instead of being swamped by his (normal-for-a-D) low
# point total. Forwards still carry suppression/PK/deployment at a combined
# 60% weight, so a defensive-minded forward (heavy PK, tough 5v5 minutes,
# good on-ice xGA) scores well even with modest points -- without needing to
# read archetype labels (which this feeds into) to detect "defensive forward".
SKATER_INDEX_WEIGHTS = {
    "F": {"production": 0.30, "corsi": 0.10, "suppression": 0.20, "pk_share": 0.15, "deployment": 0.25},
    "D": {"production": 0.10, "corsi": 0.05, "suppression": 0.30, "pk_share": 0.25, "deployment": 0.30},
}
# Suppression's own internal blend (absolute vs team-relative, see
# build_quality_proxies) -- weighted toward absolute. Pure team-relative
# punishes a great defender for having good teammates (Slavin vs. CAR's deep
# D corps); it still contributes meaningfully, just not half the signal.
SUPPRESSION_ABSOLUTE_WEIGHT = 0.7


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


def _pos_group(position: str) -> str:
    return "D" if position == "D" else "F"


def _pivot_skater_situations(rows: list[tuple]) -> dict[str, dict]:
    """rows: (playerId, season, position, team, games_played, icetime_all,
    situation, sit_icetime, points, corsi, onice_a_xgoals). One row per
    (player, situation) -- pivots to one dict per player with whichever
    situations were present (a player who never killed a penalty simply has
    no '4on5' row, which means zero PK time, not missing data)."""
    by_player: dict[str, dict] = {}
    for pid, season, position, team, gp, ice_all, situation, sit_ice, points, corsi, onice_a_xg in rows:
        key = str(pid)
        p = by_player.setdefault(key, {
            "season": season, "position": position, "team": team, "games_played": gp,
            "icetime_all": ice_all, "points_all": 0.0, "pk_icetime": 0.0,
            "icetime_5v5": 0.0, "corsi_5v5": None, "onice_xga60_5v5": None,
            "corsi_all": None, "onice_xga60_all": None,
        })
        if situation == "all":
            p["points_all"] = points or 0.0
            p["corsi_all"] = corsi
            p["onice_xga60_all"] = (onice_a_xg / sit_ice * 3600) if sit_ice else None
        elif situation == "5on5":
            p["icetime_5v5"] = sit_ice or 0.0
            p["corsi_5v5"] = corsi
            p["onice_xga60_5v5"] = (onice_a_xg / sit_ice * 3600) if sit_ice else None
        elif situation == "4on5":
            p["pk_icetime"] = sit_ice or 0.0
    return by_player


def build_quality_proxies(con) -> dict[str, dict]:
    """Returns {player_id: {"percentile", "tier_proxy", "production_season",
    "games_played", "likely_undervalued_role_player"}}.

    Composite index per skater (SKATER_INDEX_WEIGHTS): production (points/60),
    on-ice Corsi% at 5v5, on-ice xGA suppression (half league-wide absolute,
    half relative to the player's own team+position-group teammates -- pure
    team-relative washes out a great defender's signal when his teammates are
    *also* good, see the suppression_vals comment below), PK TOI share, and
    absolute 5v5 icetime (a stand-in for "top pair/top-6" deployment, since
    moneypuck's season file has no explicit line/pair rank -- using an
    absolute minutes figure rather than a share of the team's total avoids
    diluting it by however many scratches/call-ups a team happens to carry).

    Each component is converted to a 0-100 **percentile** (not a raw z-score)
    before weighting, then the weighted average of those percentiles is
    itself re-percentile-ranked into the final tier. Percentiles are bounded
    by construction, unlike z-scores: an early version weighted raw z-scores
    directly, and one player 2+ standard deviations above the mean on 5v5
    deployment alone was enough to outrank every genuinely complete two-way
    player in the pool and land a "Generational" label he plainly didn't
    deserve (strong on defensive usage, but below-average production) -- see
    d2d-roster-templates.md's Tanev investigation. Percentiles cap each
    component's maximum possible contribution at `weight * 100`, so no single
    axis can dominate the way an unbounded z-score could.

    Goalies stay GSAx-based (quality, not shape -- no defensive-weighting
    question applies the same way).

    `likely_undervalued_role_player` is kept as a trust check, not a crutch:
    with defensive value now priced in, it should rarely fire for legitimate
    role players (see d2d-roster-templates.md for the before/after)."""
    rows = con.execute(SKATER_SITUATION_SQL, _CANDIDATE_SEASONS).fetchall()
    players = _pivot_skater_situations(rows)

    # team+position-group context for suppression-relative-to-team -- keyed
    # by (season, team, pos_group).
    groups: dict[tuple, list[str]] = {}
    for pid, p in players.items():
        groups.setdefault((p["season"], p["team"], _pos_group(p["position"])), []).append(pid)

    team_group_mean_xga: dict[tuple, float] = {}
    for gkey, pids in groups.items():
        vals = [players[pid]["onice_xga60_5v5"] if players[pid]["onice_xga60_5v5"] is not None
                else players[pid]["onice_xga60_all"] for pid in pids]
        vals = [v for v in vals if v is not None]
        team_group_mean_xga[gkey] = sum(vals) / len(vals) if vals else 0.0

    skater_thresholds = _workload_threshold(
        [(pid, p["season"], p["games_played"]) for pid, p in players.items()], 1, 2, HIGH_WORKLOAD_GP_FRACTION_SKATER,
    )

    out: dict[str, dict] = {}
    for pos_group_label, positions in (("F", ("C", "L", "R")), ("D", ("D",))):
        pos_pids = [pid for pid, p in players.items() if p["position"] in positions]
        if not pos_pids:
            continue
        weights = SKATER_INDEX_WEIGHTS[pos_group_label]

        points60, corsi_vals, own_xga_vals, team_rel_xga_vals, pk_share_vals, deployment_vals = [], [], [], [], [], []
        for pid in pos_pids:
            p = players[pid]
            gkey = (p["season"], p["team"], pos_group_label)
            points60.append(p["points_all"] / p["icetime_all"] * 3600 if p["icetime_all"] else 0.0)
            corsi_vals.append(p["corsi_5v5"] if p["corsi_5v5"] is not None else (p["corsi_all"] or 0.0))
            own_xga = p["onice_xga60_5v5"] if p["onice_xga60_5v5"] is not None else (p["onice_xga60_all"] or 0.0)
            own_xga_vals.append(own_xga)
            team_rel_xga_vals.append(team_group_mean_xga[gkey] - own_xga)  # positive = better than teammates
            pk_share_vals.append(p["pk_icetime"] / p["icetime_all"] if p["icetime_all"] else 0.0)
            # Absolute 5v5 icetime (not a share of the team's total) -- a true
            # top-pair/top-6 player logs heavy 5v5 minutes regardless of how
            # many extra scratches/call-ups a team happens to be carrying,
            # which a share-of-roster metric would dilute.
            deployment_vals.append(p["icetime_5v5"])

        # Suppression blends two views: absolute (league-wide, rewards real
        # defensive quality) and team-relative (controls for playing behind a
        # leaky or a historically stacked team's defense) -- team-relative
        # alone washes out a great defender's signal when his own teammates
        # are *also* good (see d2d-roster-templates.md's Slavin/Tanev/McCabe
        # investigation: pure team-relative scored them below average because
        # they were being compared to each other). Both halves are their own
        # percentile (bounded 0-100) before averaging.
        suppression_pct = [
            SUPPRESSION_ABSOLUTE_WEIGHT * a + (1 - SUPPRESSION_ABSOLUTE_WEIGHT) * b
            for a, b in zip(_percentile_rank([-v for v in own_xga_vals]), _percentile_rank(team_rel_xga_vals))
        ]
        comp_pct = {
            "production": _percentile_rank(points60), "corsi": _percentile_rank(corsi_vals),
            "suppression": suppression_pct, "pk_share": _percentile_rank(pk_share_vals),
            "deployment": _percentile_rank(deployment_vals),
        }
        idx = [
            sum(weights[k] * comp_pct[k][i] for k in weights)
            for i in range(len(pos_pids))
        ]
        pct = _percentile_rank(idx)
        for pid, p_val in zip(pos_pids, pct):
            p = players[pid]
            tier = _tier_for_percentile(p_val, SKATER_TIER_CUTOFFS)
            out[pid] = {
                "percentile": p_val, "tier_proxy": tier, "production_season": p["season"],
                "games_played": p["games_played"],
                "likely_undervalued_role_player": tier in LOW_TIERS_SKATER and p["games_played"] >= skater_thresholds[p["season"]],
            }

    goalie_rows = con.execute(GOALIE_PRODUCTION_SQL, _CANDIDATE_SEASONS).fetchall()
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

    # D2d review's explicit validation targets: real shutdown/top-4 D who the
    # old offense-only index wrongly buried in the bottom tiers.
    validation_targets = ["Jaccob Slavin", "Chris Tanev", "Jake McCabe"]
    validation_checks = []
    for target in validation_targets:
        found = None
        for roster in teams.values():
            for p in roster:
                if p["name"] == target:
                    found = p
                    break
            if found:
                break
        if not found:
            validation_checks.append({"name": target, "found": False})
            continue
        q = found["quality_tier_proxy"]
        validation_checks.append({
            "name": target,
            "found": True,
            "tier_proxy": q["tier_proxy"] if q else None,
            "percentile": q["percentile"] if q else None,
            "likely_undervalued_role_player": q["likely_undervalued_role_player"] if q else None,
            "top4_or_better": bool(q) and q["tier_proxy"] in TOP4_OR_BETTER_TIERS,
        })

    return {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "season": CURRENT_SEASON,
        "age_reference_date": AGE_REFERENCE_DATE.isoformat(),
        "cap_hit_proxy_note": "not available -- no contracts data source scraped yet (11/13 open item)",
        "quality_tier_proxy_note": "percentile rank within position group from a composite index -- "
                                    "production, on-ice Corsi%, on-ice xGA suppression (blended absolute + "
                                    "team-relative), PK TOI share, and absolute 5v5 icetime "
                                    "(SKATER_INDEX_WEIGHTS, position-specific) for skaters; GSAx/60 for "
                                    "goalies. NOT a fitted OVR",
        "n_teams": len(teams),
        "n_players_total": sum(len(v) for v in teams.values()),
        "n_players_missing_quality_proxy": n_no_quality,
        "n_players_missing_archetype_blend": n_no_archetype,
        "validation_checks": validation_checks,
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
        "## Validation: real shutdown/top-4 D (the D2d review's explicit check)",
        "",
        "| Player | Tier proxy | Percentile | Top-4-or-better? | Undervalued flag? |",
        "|---|---|---|---|---|",
    ]
    all_pass = True
    for v in data["validation_checks"]:
        if not v["found"]:
            lines.append(f"| {v['name']} | **not found on a 2026-27 roster** | - | - | - |")
            all_pass = False
            continue
        ok = v["top4_or_better"] and not v["likely_undervalued_role_player"]
        all_pass = all_pass and ok
        lines.append(
            f"| {v['name']} | {v['tier_proxy']} | {v['percentile']:.0f} pct | "
            f"{'yes' if v['top4_or_better'] else '**NO**'} | {'no' if not v['likely_undervalued_role_player'] else '**YES (bad)**'} |"
        )
    lines.append("")
    lines.append(f"**Overall: {'PASS' if all_pass else 'FAIL -- see above'}**")
    lines += [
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
        "## Remaining undervalued-role-player flags (post-fix)",
        "",
        f"**{len(flagged)} players** still sit in a bottom quality-tier bucket despite playing roughly "
        f"the top 2/3 of games played (skaters) or top ~37% (goalies) among others in their own production",
        "season. This count went *up* after the defensive-value fix below, for a reason worth being honest",
        "about: the fallback rule now always picks each player's single fullest-games season (see",
        "`SKATER_CANDIDATE_SQL`), so a high games-played number is no longer unusual -- it's closer to the",
        "default. The flag is now a weaker signal than it was (it no longer reliably separates \"trusted",
        "regular\" from \"just played a lot because the alternative were worse\" -- e.g. an 18-year-old",
        "rookie on a thin team can trip it too) and should be read as \"worth a second look\", not a strong",
        "claim. Marked `likely_undervalued_role_player: true` in the JSON.",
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
        "- **Absolute 5v5 icetime is a proxy for \"top pair/top-6\" deployment, not a real line/pair",
        "  rank** -- moneypuck's season-summary file has no shift-level line assignment (that lives in",
        "  `reality`'s `shifts` table, used by D2c's base-rates fit, not joined in here).",
        "- **The team-relative half of suppression is computed against teammates in the same",
        "  team+position+season bucket**, which can be a small sample (a team might have only 4-6",
        "  qualifying D) -- weighted at 30% of the suppression component precisely because it's noisier",
        "  and can penalize a great defender for having good teammates (see the Slavin case).",
        "- **Each player's representative season is chosen independently** (whichever of {2026-27, last 3",
        "  completed} he played the most games in) -- the position-group comparison pool therefore mixes",
        "  seasons, which assumes on-ice rates are reasonably stable across 2023-24 through 2026-27 rather",
        "  than correcting for any league-wide era shift between them.",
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
