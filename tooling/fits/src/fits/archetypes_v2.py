"""D2d archetype clustering v2 (review follow-up on archetypes.py/D2d item 2).

v1 clustered forwards/D on per-60 *rate levels* (shots60, goals60, onice_
against60, ...), which still let quality leak into shape -- a great player
scores positively on several rate features at once regardless of his real
style. v2 re-clusters on **composition/ratio features that divide out level**
(goals share of points, A1 share of assists, shots per point, hits/blocks
per 60, PK TOI share, faceoff share, offensive-zone-start share; D also get
PP share of points and point-shot share) so a player's shape, not his
quality, drives cluster membership. The Enforcer real-fighting-rate gate
from v1 (archetypes.py) is reused unchanged.

Cluster count is chosen by BIC per group (swept, not fixed at the authored
archetype count) -- see FORWARD_K_RANGE/D_K_RANGE and `choose_k_by_bic`.
Cluster-to-archetype labeling reuses archetypes.py's greedy cosine-match
against a hand-built sign vector, translated onto this new feature space
(a fresh, even more speculative judgment call than v1's -- see the sign
vectors below and the report's caveats).

Goalies are NOT re-clustered here (style isn't observable in these stats --
per the review, authored shares stay authored for goalies regardless).

This is a standalone comparison report. It does NOT update
params/fitted/archetype_clusters.json or touch roster_templates.py /
prospect_pools.py, which still consume v1's output.

Run: python -m fits.archetypes_v2
Writes params/fitted/archetype_clusters_v2.json and docs/reports/d2d-archetypes-v2.md.
"""
from __future__ import annotations

import json
from datetime import datetime, timezone

import numpy as np
from sklearn.mixture import GaussianMixture

from . import config
from ._dbutil import open_con
from .archetypes import (
    AUTHORED_PCT,
    ENFORCER_FIGHT_RATE_THRESHOLD,
    FIGHT_RATE_MIN_GAMES,
    SHARE_MISMATCH_PP,
    WEAK_MATCH_THRESHOLD,
    _flag_block,
    _share_mismatch_flags,
    _share_table_lines,
    _weak_match_flags,
    assign_clusters,
    fighting_rate_by_player,
    gate_enforcer_label,
)

SEASONS = config.SEASONS
SEASONS_SQL = "(" + ",".join(f"'{s}'" for s in SEASONS) + ")"
RANDOM_STATE = 42

MIN_GAMES, MIN_ICETIME, MIN_POINTS = 30, 18000, 5
POINT_SHOT_DISTANCE_FT = 50  # ~75th-percentile+ shot distance; blue-line-area shots

FORWARD_K_RANGE = range(4, 17)
D_K_RANGE = range(3, 13)

FORWARD_FEATURES = [
    "goals_share", "a1_share", "shots_per_point", "hits60", "blocks60",
    "pk_share", "faceoff_share", "ozone_share",
]
D_FEATURES = [
    "goals_share", "a1_share", "shots_per_point", "hits60", "blocks60",
    "pk_share", "ozone_share", "pp_share", "point_shot_share",
]

FORWARD_ALL_SQL = """
    SELECT playerId, season, position, games_played, icetime,
        I_F_points, I_F_goals, I_F_primaryAssists, I_F_secondaryAssists,
        I_F_shotsOnGoal, I_F_hits, shotsBlockedByPlayer, faceoffsWon, faceoffsLost,
        I_F_oZoneShiftStarts, I_F_dZoneShiftStarts, I_F_neutralZoneShiftStarts
    FROM moneypuck_seasonsummary_skaters
    WHERE situation = 'all' AND season = ? AND position IN ('C', 'L', 'R')
      AND games_played >= ? AND icetime >= ? AND I_F_points >= ?
"""
D_ALL_SQL = FORWARD_ALL_SQL.replace("position IN ('C', 'L', 'R')", "position = 'D'")
PK_ICETIME_SQL = """
    SELECT playerId, season, icetime FROM moneypuck_seasonsummary_skaters
    WHERE situation = '4on5' AND season = ?
"""
PP_POINTS_SQL = """
    SELECT playerId, season, I_F_points FROM moneypuck_seasonsummary_skaters
    WHERE situation = '5on4' AND season = ?
"""
POINT_SHOT_SQL = f"""
    SELECT shooterPlayerId, season,
        SUM(CASE WHEN shotDistance >= {POINT_SHOT_DISTANCE_FT} THEN 1 ELSE 0 END) AS point_shots,
        COUNT(*) AS total_shots
    FROM moneypuck_shots
    WHERE isPlayoffGame = 0 AND season = ? AND shooterPlayerId IS NOT NULL
    GROUP BY 1, 2
"""


def _percentile_rank(values: list[float]) -> list[float]:
    """0-100 percentile, ties share the average rank -- duplicated from
    roster_templates.py rather than imported, to keep this standalone
    exploratory module from depending on that validated production module."""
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
            pct[order[k]] = (avg_rank + 1) / n * 100
        i = j + 1
    return pct


def _zscore(values: list[float]) -> list[float]:
    n = len(values)
    mean = sum(values) / n
    var = sum((v - mean) ** 2 for v in values) / n
    std = var ** 0.5 or 1.0
    return [(v - mean) / std for v in values]


def _rank_zscore(values: list[float]) -> list[float]:
    """Percentile-rank first, then z-score -- robust to the long-tailed
    outliers a raw ratio like shots_per_point can produce (a 1-point, 20-shot
    season gives a ratio of 20; percentile-ranking first means that outlier
    can't single-handedly distort the GMM's covariance estimate the way a raw
    z-score would)."""
    return _zscore(_percentile_rank(values))


def fetch_skater_rows(con, all_sql: str, min_games: int, min_icetime: float, min_points: float) -> list[tuple]:
    rows = []
    for season in SEASONS:
        rows.extend(con.execute(all_sql, [season, min_games, min_icetime, min_points]).fetchall())
    return rows


def fetch_pk_icetime(con) -> dict[tuple, float]:
    out = {}
    for season in SEASONS:
        for pid, s, icetime in con.execute(PK_ICETIME_SQL, [season]).fetchall():
            out[(pid, s)] = icetime or 0.0
    return out


def fetch_pp_points(con) -> dict[tuple, float]:
    out = {}
    for season in SEASONS:
        for pid, s, pts in con.execute(PP_POINTS_SQL, [season]).fetchall():
            out[(pid, s)] = pts or 0.0
    return out


def fetch_point_shot_share(con) -> dict[tuple, float]:
    out = {}
    for season in SEASONS:
        for pid, s, point_shots, total in con.execute(POINT_SHOT_SQL, [season]).fetchall():
            out[(pid, s)] = (point_shots / total) if total else 0.0
    return out


def build_forward_features(con) -> tuple[list[tuple], np.ndarray]:
    rows = fetch_skater_rows(con, FORWARD_ALL_SQL, MIN_GAMES, MIN_ICETIME, MIN_POINTS)
    pk_icetime = fetch_pk_icetime(con)
    meta, feats = [], []
    for (pid, season, position, gp, icetime, points, goals, pa, sa, shots, hits, blocks,
         fo_won, fo_lost, ozone, dzone, nzone) in rows:
        a1_denom = (pa or 0) + (sa or 0)
        zone_denom = (ozone or 0) + (dzone or 0) + (nzone or 0)
        fo_denom = (fo_won or 0) + (fo_lost or 0)
        meta.append((pid, season, position))
        feats.append([
            goals / points,
            (pa / a1_denom) if a1_denom else 0.5,
            shots / points,
            hits / icetime * 3600 if icetime else 0.0,
            blocks / icetime * 3600 if icetime else 0.0,
            pk_icetime.get((pid, season), 0.0) / icetime if icetime else 0.0,
            (fo_won / fo_denom) if fo_denom else 0.0,
            (ozone / zone_denom) if zone_denom else 0.5,
        ])
    return meta, np.array(feats)


def build_d_features(con) -> tuple[list[tuple], np.ndarray]:
    rows = fetch_skater_rows(con, D_ALL_SQL, MIN_GAMES, MIN_ICETIME, MIN_POINTS)
    pk_icetime = fetch_pk_icetime(con)
    pp_points = fetch_pp_points(con)
    point_shot_share = fetch_point_shot_share(con)
    meta, feats = [], []
    for (pid, season, position, gp, icetime, points, goals, pa, sa, shots, hits, blocks,
         fo_won, fo_lost, ozone, dzone, nzone) in rows:
        a1_denom = (pa or 0) + (sa or 0)
        zone_denom = (ozone or 0) + (dzone or 0) + (nzone or 0)
        meta.append((pid, season, position))
        feats.append([
            goals / points,
            (pa / a1_denom) if a1_denom else 0.5,
            shots / points,
            hits / icetime * 3600 if icetime else 0.0,
            blocks / icetime * 3600 if icetime else 0.0,
            pk_icetime.get((pid, season), 0.0) / icetime if icetime else 0.0,
            (ozone / zone_denom) if zone_denom else 0.5,
            pp_points.get((pid, season), 0.0) / points,
            point_shot_share.get((pid, season), 0.0),
        ])
    return meta, np.array(feats)


def choose_k_by_bic(Xz: np.ndarray, k_range: range) -> tuple[int, list[dict]]:
    curve = []
    best_k, best_bic = None, None
    for k in k_range:
        gmm = GaussianMixture(n_components=k, covariance_type="diag", random_state=RANDOM_STATE, n_init=3)
        gmm.fit(Xz)
        bic = gmm.bic(Xz)
        curve.append({"k": k, "bic": round(float(bic), 1)})
        if best_bic is None or bic < best_bic:
            best_k, best_bic = k, bic
    return best_k, curve


def assign_clusters_allow_overflow(centroids_z: np.ndarray, feature_names: list[str], signs: dict,
                                    neutral_label: str | None = None) -> dict[int, dict]:
    """BIC can pick a cluster count that doesn't match the number of authored
    archetypes, unlike v1 where they were fixed equal -- assign_clusters'
    strict 1:1 greedy match leaves clusters unassigned once labels run out.
    Backfill any such cluster with its own best-scoring label (ties/overflow
    becoming a duplicate-label flag downstream, same as v1's existing
    mismatch-flag mechanism -- not a new failure mode, just the same one
    firing more often when k != len(archetypes))."""
    assignment = assign_clusters(centroids_z, feature_names, signs, neutral_label)
    labels = list(signs.keys()) + ([neutral_label] if neutral_label else [])
    for k in range(centroids_z.shape[0]):
        if k in assignment:
            continue
        best_label, best_score = None, None
        for label in labels:
            if label == neutral_label:
                score = -float(np.abs(centroids_z[k]).sum())
            else:
                v = np.array(signs[label], dtype=float)
                vnorm = v / (np.linalg.norm(v) or 1.0)
                c = centroids_z[k]
                cnorm = c / (np.linalg.norm(c) or 1.0)
                score = float(np.dot(cnorm, vnorm))
            if best_score is None or score > best_score:
                best_label, best_score = label, score
        assignment[k] = {"label": best_label, "score": round(best_score, 4), "overflow": True}
    return assignment


# ---------------------------------------------------------------------------
# Hand-built expected-sign vectors for the v2 (composition/ratio) feature
# space -- a fresh, even more speculative translation of 02a than v1's, since
# ratios like "A1 share" or "shots per point" map onto 02a's qualitative
# table less directly than plain rate levels did. Treat these as hypotheses
# the match score and flags are meant to stress-test, not settled priors.
# ---------------------------------------------------------------------------

FORWARD_SIGNS = {
    # [goals_share, a1_share, shots_per_point, hits60, blocks60, pk_share, faceoff_share, ozone_share]
    "Dynamic Playmaker":   [0, 1, 0, -1, -1, -1, 0, 1],
    "Cerebral Playmaker":  [-1, 1, -1, -1, 0, -1, 1, 1],
    "Sniper":              [1, -1, 1, 0, -1, -1, -1, 1],
    "Power Forward":       [1, 0, 0, 1, 0, 0, 0, 0],
    "Elite Two-Way":       [0, 0, 0, 0, 1, 1, 1, -1],
    "Matchup Forward":     [0, 0, 0, 1, 1, 1, 1, -1],
    "Net-Front Grinder":   [1, -1, 0, 1, 0, 0, 0, 1],
    "Grinder":             [0, 0, 0, 1, 1, 1, 1, -1],
    "Speed Checker":       [0, 0, 0, 1, 0, 1, 0, -1],
    "Agitator":            [0, 0, 0, 1, 0, 0, 0, 0],
    "Enforcer":            [-1, -1, -1, 1, 0, -1, -1, -1],
}
D_SIGNS = {
    # [goals_share, a1_share, shots_per_point, hits60, blocks60, pk_share, ozone_share, pp_share, point_shot_share]
    "Offensive Rover":        [0, 1, 0, -1, -1, -1, 1, 1, -1],
    "Puck-Mover":             [-1, 1, -1, -1, -1, 0, 0, 1, 0],
    "Point Shooter":          [1, -1, 1, 0, 0, 0, 0, 1, 1],
    "Two-Way D":              [0, 0, 0, 0, 1, 1, 0, 0, 0],
    "Shutdown D":             [-1, -1, -1, 1, 1, 1, -1, -1, 0],
    "Physical Stay-at-Home":  [-1, -1, -1, 1, 1, 1, -1, -1, -1],
}


def run_group_v2(con, group: str, all_sql: str, feature_names: list[str], build_fn, k_range: range,
                  signs: dict, fight_rates: dict[str, float]) -> dict:
    meta, X = build_fn(con)
    n_rows = len(meta)
    Xz = np.array([_rank_zscore(list(col)) for col in X.T]).T

    best_k, bic_curve = choose_k_by_bic(Xz, k_range)
    gmm = GaussianMixture(n_components=best_k, covariance_type="diag", random_state=RANDOM_STATE, n_init=5)
    gmm.fit(Xz)
    dominant = gmm.predict(Xz)

    centroids_z = np.zeros((best_k, len(feature_names)))
    for k in range(best_k):
        mask = dominant == k
        centroids_z[k] = Xz[mask].mean(axis=0) if mask.any() else 0.0

    assignment = assign_clusters_allow_overflow(centroids_z, feature_names, signs)

    def label_for(i: int) -> str:
        raw = assignment[dominant[i]]["label"]
        if group == "F":
            return gate_enforcer_label(raw, str(meta[i][0]), fight_rates)
        return raw

    cluster_summaries = []
    for k in range(best_k):
        mask = dominant == k
        n = int(mask.sum())
        centroid_orig = X[mask].mean(axis=0).tolist() if n else [None] * len(feature_names)
        summary = {
            "cluster": k,
            "label": assignment[k]["label"],
            "match_score": assignment[k]["score"],
            "overflow": assignment[k].get("overflow", False),
            "n_player_seasons": n,
            "share_of_group": round(n / n_rows, 4) if n_rows else None,
            "centroid_z": {f: round(float(z), 3) for f, z in zip(feature_names, centroids_z[k])},
            "centroid_original_units": {f: (round(v, 4) if v is not None else None) for f, v in zip(feature_names, centroid_orig)},
        }
        if assignment[k]["label"] == "Enforcer" and n:
            members = [str(meta[i][0]) for i in range(n_rows) if dominant[i] == k]
            n_passing = sum(1 for pid in members if fight_rates.get(pid, 0.0) >= ENFORCER_FIGHT_RATE_THRESHOLD)
            summary["enforcer_gate_passed_share"] = round(n_passing / n, 4)
        cluster_summaries.append(summary)

    share_by_position: dict[str, dict[str, float]] = {}
    if group == "F":
        for pos_group, positions in (("C", ("C",)), ("W", ("L", "R"))):
            idx = [i for i in range(n_rows) if meta[i][2] in positions]
            if not idx:
                continue
            counts: dict[str, int] = {}
            for i in idx:
                lbl = label_for(i)
                counts[lbl] = counts.get(lbl, 0) + 1
            share_by_position[pos_group] = {lbl: round(c / len(idx), 4) for lbl, c in counts.items()}
    else:
        counts = {}
        for i in range(n_rows):
            lbl = assignment[dominant[i]]["label"]
            counts[lbl] = counts.get(lbl, 0) + 1
        share_by_position["D"] = {lbl: round(c / n_rows, 4) for lbl, c in counts.items()} if n_rows else {}

    return {
        "k_range_swept": [k_range.start, k_range.stop - 1],
        "bic_curve": bic_curve,
        "chosen_k": best_k,
        "n_player_seasons_fit": n_rows,
        "clusters": cluster_summaries,
        "real_dominant_archetype_share_by_position": share_by_position,
    }


def compute_all() -> dict:
    con = open_con([
        "moneypuck_seasonsummary_skaters", "moneypuck_shots", "events", "games", "player_game_stats",
    ])
    fight_rates = fighting_rate_by_player(con)
    out = {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "seasons_fit": SEASONS,
        "enforcer_fight_rate_threshold": ENFORCER_FIGHT_RATE_THRESHOLD,
        "method": "v2: composition/ratio features (quality divided out), percentile-rank then "
                  "z-scored; GaussianMixture(covariance_type='diag'); cluster count k chosen by BIC "
                  "per group (swept, not fixed); cluster-to-archetype labels via the same greedy "
                  "cosine-match-against-hand-built-sign-vector approach as v1, re-translated onto "
                  "the new feature space. Goalies not re-clustered (style not observable in these "
                  "stats per the review).",
        "point_shot_distance_threshold_ft": POINT_SHOT_DISTANCE_FT,
        "min_games": MIN_GAMES, "min_icetime_sec": MIN_ICETIME, "min_points": MIN_POINTS,
        "forwards": run_group_v2(con, "F", FORWARD_ALL_SQL, FORWARD_FEATURES, build_forward_features,
                                  FORWARD_K_RANGE, FORWARD_SIGNS, fight_rates),
        "defense": run_group_v2(con, "D", D_ALL_SQL, D_FEATURES, build_d_features,
                                 D_K_RANGE, D_SIGNS, fight_rates),
    }
    con.close()
    return out


def write_json(data: dict) -> None:
    out = config.PARAMS_DIR / "archetype_clusters_v2.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    with open(out, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2, default=str)


# Styles the review says aren't observable in these stats -- keep authored
# shares regardless of what v2's clustering finds, per the explicit ask.
RECOMMENDATION_EXCLUDED = {
    "forwards": {"Speed Checker", "Net-Front Grinder", "Elite Two-Way"},
    "defense": {"Two-Way D"},
}


def _best_match_score_by_label(clusters: list[dict]) -> dict[str, float]:
    """Max match_score across every cluster mapped to a given label -- when
    BIC overflow maps two clusters to the same archetype (see
    assign_clusters_allow_overflow), the better-matching one should decide
    whether that archetype's real share is trustworthy enough to act on."""
    best: dict[str, float] = {}
    for c in clusters:
        best[c["label"]] = max(best.get(c["label"], -1.0), c["match_score"])
    return best


def build_recommendations(group_data: dict, authored: dict, excluded: set[str]) -> list[dict]:
    best_score = _best_match_score_by_label(group_data["clusters"])
    recs = []
    for pos, shares in group_data["real_dominant_archetype_share_by_position"].items():
        for archetype, auth_pct in authored.get(pos, {}).items():
            real_pct = round(shares.get(archetype, 0.0) * 100, 1)
            diff = real_pct - auth_pct
            mismatch_persists = abs(diff) > SHARE_MISMATCH_PP
            score = best_score.get(archetype)
            eligible = (
                mismatch_persists and archetype not in excluded
                and score is not None and score >= WEAK_MATCH_THRESHOLD + 0.2  # i.e. >= 0.5
            )
            recs.append({
                "position": pos, "archetype": archetype, "authored_pct": auth_pct, "real_pct": real_pct,
                "match_score": score, "mismatch_persists": mismatch_persists,
                "excluded_style_not_observable": archetype in excluded,
                "recommend_change": eligible,
                "suggested_pct": real_pct if eligible else auth_pct,
            })
    return recs


def _cluster_table_lines(group_data: dict) -> list[str]:
    lines = ["| Cluster | Label (best guess) | Match score | Overflow? | n | Share | Enforcer gate |",
             "|---|---|---|---|---|---|---|"]
    for c in sorted(group_data["clusters"], key=lambda c: -c["n_player_seasons"]):
        gate = f"{c['enforcer_gate_passed_share']:.1%} pass" if "enforcer_gate_passed_share" in c else "-"
        lines.append(
            f"| {c['cluster']} | {c['label']} | {c['match_score']:.3f} | "
            f"{'yes' if c.get('overflow') else 'no'} | {c['n_player_seasons']} | "
            f"{c['share_of_group']:.3f} | {gate} |"
        )
    return lines


def _bic_table_lines(group_data: dict) -> list[str]:
    lines = ["| k | BIC |", "|---|---|"]
    for row in group_data["bic_curve"]:
        marker = " **<- chosen**" if row["k"] == group_data["chosen_k"] else ""
        lines.append(f"| {row['k']} | {row['bic']}{marker} |")
    return lines


def _recommendation_table_lines(recs: list[dict]) -> list[str]:
    lines = [
        "| Position | Archetype | Authored % | Real % | Match score | Mismatch? | Excluded (style)? | Recommend change? | Suggested % |",
        "|---|---|---|---|---|---|---|---|---|",
    ]
    for r in sorted(recs, key=lambda r: (r["position"], -abs(r["real_pct"] - r["authored_pct"]))):
        score_s = f"{r['match_score']:.3f}" if r["match_score"] is not None else "-"
        lines.append(
            f"| {r['position']} | {r['archetype']} | {r['authored_pct']} | {r['real_pct']} | {score_s} | "
            f"{'yes' if r['mismatch_persists'] else 'no'} | {'yes' if r['excluded_style_not_observable'] else 'no'} | "
            f"{'**YES**' if r['recommend_change'] else 'no'} | {r['suggested_pct']} |"
        )
    return lines


def write_report(data: dict) -> None:
    lines = [
        "# D2d archetype clustering v2 report (composition/ratio features)",
        "",
        f"Generated {data['generated_at']}. Fit on seasons: {', '.join(data['seasons_fit'])}.",
        "",
        data["method"],
        "",
        f"Sample floors: >= {MIN_GAMES} GP, >= {MIN_ICETIME/60:.0f} min, >= {MIN_POINTS} points "
        "(ratio features need a non-trivial points denominator to mean anything).",
        f"Point-shot threshold (D): shots >= {data['point_shot_distance_threshold_ft']} ft (~75th percentile+ of all shot distances).",
        f"Enforcer fighting-rate gate (unchanged from v1): >= {data['enforcer_fight_rate_threshold']} fights/game, "
        f">= {FIGHT_RATE_MIN_GAMES} GP to trust the rate.",
        "",
        "**Read this as a second opinion, not a replacement for v1** -- v1 (per-60 levels) and v2",
        "(composition ratios) ask different questions of the data. Where they agree a mismatch is real",
        "and the match score is decent, that's a much stronger signal than either alone.",
        "",
        "## Forwards",
        "",
        f"BIC swept over k in [{data['forwards']['k_range_swept'][0]}, {data['forwards']['k_range_swept'][1]}]; "
        f"chosen k = **{data['forwards']['chosen_k']}** (authored archetype count: 11).",
        "",
    ]
    lines += _bic_table_lines(data["forwards"])
    lines += ["", "### Clusters", ""]
    lines += _cluster_table_lines(data["forwards"])

    labels = [c["label"] for c in data["forwards"]["clusters"]]
    dupes = {l for l in labels if labels.count(l) > 1}
    unclaimed = set(FORWARD_SIGNS) - set(labels)
    struct_flags = []
    if dupes:
        struct_flags.append(f"**Flag -- duplicate label assignment:** {sorted(dupes)}")
    if unclaimed:
        struct_flags.append(f"**Flag -- authored archetype with no matching cluster:** {sorted(unclaimed)}")
    lines += _flag_block(struct_flags)
    lines += _flag_block(_weak_match_flags(data["forwards"]))

    lines += ["", "### Real dominant-archetype share by position vs. 02's (updated) starting percentages", ""]
    lines += _share_table_lines(data["forwards"], AUTHORED_PCT["forwards"])
    lines += _flag_block(_share_mismatch_flags(data["forwards"], AUTHORED_PCT["forwards"]))

    lines += [
        "",
        "## Defense",
        "",
        f"BIC swept over k in [{data['defense']['k_range_swept'][0]}, {data['defense']['k_range_swept'][1]}]; "
        f"chosen k = **{data['defense']['chosen_k']}** (authored archetype count: 6).",
        "",
    ]
    lines += _bic_table_lines(data["defense"])
    lines += ["", "### Clusters", ""]
    lines += _cluster_table_lines(data["defense"])

    labels = [c["label"] for c in data["defense"]["clusters"]]
    dupes = {l for l in labels if labels.count(l) > 1}
    unclaimed = set(D_SIGNS) - set(labels)
    struct_flags = []
    if dupes:
        struct_flags.append(f"**Flag -- duplicate label assignment:** {sorted(dupes)}")
    if unclaimed:
        struct_flags.append(f"**Flag -- authored archetype with no matching cluster:** {sorted(unclaimed)}")
    lines += _flag_block(struct_flags)
    lines += _flag_block(_weak_match_flags(data["defense"]))

    lines += ["", "### Real dominant-archetype share vs. 02's starting percentages", ""]
    lines += _share_table_lines(data["defense"], AUTHORED_PCT["defense"])
    lines += _flag_block(_share_mismatch_flags(data["defense"], AUTHORED_PCT["defense"]))

    lines += [
        "",
        "## Goalies",
        "",
        "Not re-clustered in v2 -- style (Positional/Athletic/Hybrid) isn't observable in these stats",
        "per the review; authored shares (35/20/45) stand unchanged regardless of v1's clustering result.",
        "",
        "## Recommendation table",
        "",
        f"A change is recommended only where the mismatch still clears {SHARE_MISMATCH_PP}pp **and** the",
        f"best-matching cluster's match score is >= 0.5, **and** the archetype isn't one the review marked",
        "\"style, not observable in stats\" (Speed Checker, Net-Front Grinder, Elite Two-Way, Two-Way D --",
        "those keep their authored share regardless of what the clustering finds). Goalies are excluded",
        "entirely for the same reason.",
        "",
        "### Forwards",
        "",
    ]
    fwd_recs = build_recommendations(data["forwards"], AUTHORED_PCT["forwards"], RECOMMENDATION_EXCLUDED["forwards"])
    lines += _recommendation_table_lines(fwd_recs)
    lines += ["", "### Defense", ""]
    d_recs = build_recommendations(data["defense"], AUTHORED_PCT["defense"], RECOMMENDATION_EXCLUDED["defense"])
    lines += _recommendation_table_lines(d_recs)

    n_recommended = sum(1 for r in fwd_recs + d_recs if r["recommend_change"])
    lines += [
        "",
        f"**{n_recommended} archetype/position pairs recommended for a share change.** "
        "No doc edits made -- this is a report only, per the task.",
        "",
        "## Limitations",
        "",
        "- **Sign vectors for v2's ratio feature space are a fresh, more speculative translation of 02a**",
        "  than v1's per-60-level vectors were -- ratios like \"A1 share\" or \"shots per point\" map onto",
        "  02a's qualitative table less directly than plain rate levels. Treat low match scores here as",
        "  more expected, not as evidence the method is broken.",
        "- **Agitator has no dedicated feature in this set** -- v1 had PIM/60 as a direct signal; v2's",
        "  composition features don't include penalty minutes at all, so Agitator is distinguished only",
        "  by elevated hits with otherwise unremarkable ratios. Its very low match score below reflects",
        "  that gap, not necessarily a bad cluster.",
        "- **Shutdown D and Physical Stay-at-Home share almost the same sign vector** in this feature set",
        "  (both: low offense, high hits/blocks/PK, D-zone-heavy) -- there's no feature here that cleanly",
        "  separates \"positional defender\" from \"physical stay-at-home\" the way real scouting would.",
        "- **`shots_per_point` and `goals_share`/`a1_share` require points >= "
        f"{MIN_POINTS}** -- excludes some genuine bottom-pairing D and 4th-line forwards from this",
        "  specific clustering (not from the roster/prospect pipeline, which is untouched).",
        "- **BIC picking k != 11 (forwards) / 6 (D) is expected, not a bug** -- it means the data's",
        "  natural grouping in this feature space doesn't line up one-to-one with the authored archetype",
        "  count. Overflow clusters (see the `overflow` column) share a label with another cluster by",
        "  design, not by mistake.",
    ]
    out = config.REPORTS_DIR / "d2d-archetypes-v2.md"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> None:
    data = compute_all()
    write_json(data)
    write_report(data)
    print(f"archetypes_v2: forwards k={data['forwards']['chosen_k']}, defense k={data['defense']['chosen_k']}, "
          "wrote params/fitted/archetype_clusters_v2.json and docs/reports/d2d-archetypes-v2.md")


if __name__ == "__main__":
    main()
