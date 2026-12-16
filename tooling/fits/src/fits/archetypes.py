"""D2d item 2: archetype discovery (11's "Archetype discovery" enabler) --
GMM soft clustering over real per-60/per-shot rate profiles, separate for
forwards (C+W shared pool), D and goalies, mapped onto 02/02a's authored
archetypes.

This does NOT change the authored archetype list. It fits a data-driven
clustering with the same cluster *count* as each position group's authored
archetype list (11 forward, 6 D, 3 goalie), then proposes a best-guess label
for each discovered cluster by comparing its standardized feature centroid
against a hand-built "expected sign" vector per archetype, translated from
02a's +++ / --- shape table onto the real rate stats we actually have
(there's no "agility" or "vision" in public data -- these are proxies, a
judgment call, not a measurement). Mismatches/ambiguous matches are flagged,
not silently resolved, per the task.

Source: moneypuck_seasonsummary_{skaters,goalies} (situation='all', regular
season), completed seasons for fitting (2019-20 to 2025-26). The fitted
scaler+GMM is then applied (transform only, never refit) to 2026-27's partial
season to produce current-roster archetype assignments for roster_templates.py
and prospect_pools.py to consume.

Run: python -m fits.archetypes
Writes params/fitted/archetype_clusters.json and docs/reports/d2d-archetypes.md.
"""
from __future__ import annotations

import json
from datetime import datetime, timezone

import numpy as np
from sklearn.mixture import GaussianMixture

from . import config
from ._dbutil import open_con

SEASONS = config.SEASONS
SEASONS_SQL = "(" + ",".join(f"'{s}'" for s in SEASONS) + ")"
CURRENT_SEASON = config.CURRENT_SEASON

RANDOM_STATE = 42

# D2d review fix: Enforcer is reserved for players with a real fighting
# record, not just "low-skill, physical, little offense" -- that broader
# shape also matches ordinary 4th-line grinders, which is why the empirical
# cluster first assigned "Enforcer" ran at ~8-12% share vs. 02's authored 1%.
# Threshold picked from the real distribution (events/player_game_stats,
# completed seasons): among skaters with >= FIGHT_RATE_MIN_GAMES games
# played, the 90th percentile of fights/game is ~0.035 and the 97th-98th is
# ~0.09-0.11 -- 0.10 (one fighting major roughly every 10 games) sits just
# above that knee and, spot-checked by name, picks out recognizable real
# fighters (Deslauriers, Olivier, MacDermid, Borowiecki, ...), not ordinary
# bottom-six wingers.
ENFORCER_FIGHT_RATE_THRESHOLD = 0.10
FIGHT_RATE_MIN_GAMES = 20  # below this, a rate is mostly sample noise

FIGHTING_RATE_SQL = f"""
    WITH fights AS (
        SELECT e.committed_by_player_id AS player_id, COUNT(*) AS n_fights
        FROM events e JOIN games g ON g.game_id = e.game_id
        WHERE e.type_desc_key = 'penalty' AND e.penalty_desc_key = 'fighting'
          AND g.game_type = 2 AND g.season IN {SEASONS_SQL}
        GROUP BY 1
    ),
    gp AS (
        SELECT player_id, COUNT(DISTINCT game_id) AS games_played
        FROM player_game_stats
        WHERE position != 'G' AND season IN {SEASONS_SQL}
        GROUP BY 1
    )
    SELECT gp.player_id, COALESCE(fights.n_fights, 0) AS n_fights, gp.games_played
    FROM gp LEFT JOIN fights ON fights.player_id = gp.player_id
    WHERE gp.games_played >= {FIGHT_RATE_MIN_GAMES}
"""


def fighting_rate_by_player(con) -> dict[str, float]:
    rows = con.execute(FIGHTING_RATE_SQL).fetchall()
    return {str(pid): n_fights / gp for pid, n_fights, gp in rows}


def gate_enforcer_label(label: str, player_id: str, fight_rates: dict[str, float]) -> str:
    """Only real fighters keep the Enforcer label; everyone else the cluster
    would have called Enforcer folds into Grinder instead (per the D2d
    review). A player with too little sample to trust a rate (missing from
    `fight_rates` -- under FIGHT_RATE_MIN_GAMES games) defaults to Grinder,
    not Enforcer, since there's no evidence either way."""
    if label != "Enforcer":
        return label
    return "Enforcer" if fight_rates.get(player_id, 0.0) >= ENFORCER_FIGHT_RATE_THRESHOLD else "Grinder"


# ---------------------------------------------------------------------------
# Feature definitions
# ---------------------------------------------------------------------------

FORWARD_FEATURES = [
    "shots60", "goals60", "pa60", "sa60", "sh_pct", "hd_share",
    "corsi", "hits60", "pim60", "tk60", "gv60", "faceoff_pct", "onice_against60",
]
D_FEATURES = [
    "shots60", "goals60", "pa60", "sa60", "corsi", "hits60",
    "blocked60", "pim60", "tk60", "gv60", "onice_against60", "shotattempts60",
]
GOALIE_FEATURES = ["save_pct", "ld_save_pct", "hd_save_pct", "hd_minus_ld", "rebound_rate", "freeze_rate", "play_stopped_rate"]

FORWARD_SQL = f"""
    SELECT playerId, season, position, games_played, icetime,
        I_F_shotsOnGoal / NULLIF(icetime, 0) * 3600 AS shots60,
        I_F_goals / NULLIF(icetime, 0) * 3600 AS goals60,
        I_F_primaryAssists / NULLIF(icetime, 0) * 3600 AS pa60,
        I_F_secondaryAssists / NULLIF(icetime, 0) * 3600 AS sa60,
        COALESCE(CASE WHEN I_F_shotsOnGoal > 0 THEN I_F_goals / I_F_shotsOnGoal END, 0.0) AS sh_pct,
        COALESCE(CASE WHEN I_F_shotsOnGoal > 0 THEN I_F_highDangerShots / I_F_shotsOnGoal END, 0.0) AS hd_share,
        onIce_corsiPercentage AS corsi,
        I_F_hits / NULLIF(icetime, 0) * 3600 AS hits60,
        I_F_penalityMinutes / NULLIF(icetime, 0) * 3600 AS pim60,
        I_F_takeaways / NULLIF(icetime, 0) * 3600 AS tk60,
        I_F_giveaways / NULLIF(icetime, 0) * 3600 AS gv60,
        COALESCE(CASE WHEN (faceoffsWon + faceoffsLost) > 0
                      THEN faceoffsWon::DOUBLE / (faceoffsWon + faceoffsLost) END, 0.0) AS faceoff_pct,
        OnIce_A_shotAttempts / NULLIF(icetime, 0) * 3600 AS onice_against60
    FROM moneypuck_seasonsummary_skaters
    WHERE situation = 'all' AND season = ? AND position IN ('C', 'L', 'R')
      AND games_played >= ? AND icetime >= ?
"""
D_SQL = f"""
    SELECT playerId, season, position, games_played, icetime,
        I_F_shotsOnGoal / NULLIF(icetime, 0) * 3600 AS shots60,
        I_F_goals / NULLIF(icetime, 0) * 3600 AS goals60,
        I_F_primaryAssists / NULLIF(icetime, 0) * 3600 AS pa60,
        I_F_secondaryAssists / NULLIF(icetime, 0) * 3600 AS sa60,
        onIce_corsiPercentage AS corsi,
        I_F_hits / NULLIF(icetime, 0) * 3600 AS hits60,
        shotsBlockedByPlayer / NULLIF(icetime, 0) * 3600 AS blocked60,
        I_F_penalityMinutes / NULLIF(icetime, 0) * 3600 AS pim60,
        I_F_takeaways / NULLIF(icetime, 0) * 3600 AS tk60,
        I_F_giveaways / NULLIF(icetime, 0) * 3600 AS gv60,
        OnIce_A_shotAttempts / NULLIF(icetime, 0) * 3600 AS onice_against60,
        I_F_shotAttempts / NULLIF(icetime, 0) * 3600 AS shotattempts60
    FROM moneypuck_seasonsummary_skaters
    WHERE situation = 'all' AND season = ? AND position = 'D'
      AND games_played >= ? AND icetime >= ?
"""
GOALIE_SQL = f"""
    SELECT playerId, season, games_played, icetime,
        CASE WHEN ongoal > 0 THEN 1 - goals / ongoal END AS save_pct,
        CASE WHEN lowDangerShots > 0 THEN 1 - lowDangerGoals / lowDangerShots END AS ld_save_pct,
        CASE WHEN highDangerShots > 0 THEN 1 - highDangerGoals / highDangerShots END AS hd_save_pct,
        CASE WHEN ongoal > 0 THEN rebounds / ongoal END AS rebound_rate,
        CASE WHEN ongoal > 0 THEN "freeze" / ongoal END AS freeze_rate,
        CASE WHEN ongoal > 0 THEN playStopped / ongoal END AS play_stopped_rate
    FROM moneypuck_seasonsummary_goalies
    WHERE situation = 'all' AND season = ? AND games_played >= ? AND icetime >= ?
"""

FWD_MIN_GAMES, FWD_MIN_ICETIME = 30, 18000  # 300 min
D_MIN_GAMES, D_MIN_ICETIME = 30, 18000
G_MIN_GAMES, G_MIN_ICETIME = 15, 36000  # ~10 games worth at ~60min

CURRENT_FWD_MIN_GAMES, CURRENT_FWD_MIN_ICETIME = 8, 3000
CURRENT_D_MIN_GAMES, CURRENT_D_MIN_ICETIME = 8, 3000
CURRENT_G_MIN_GAMES, CURRENT_G_MIN_ICETIME = 5, 9000


def _fetch(con, sql: str, season: str, min_games: int, min_icetime: float) -> list[tuple]:
    return con.execute(sql, [season, min_games, min_icetime]).fetchall()


def _rows_to_matrix(rows: list[tuple], n_meta: int) -> tuple[list[tuple], np.ndarray]:
    """rows: (playerId, season, [position,] games_played, icetime, *features).
    Splits off the first n_meta columns as metadata, rest as the float feature
    matrix. hd_save_pct depends on ld_save_pct for goalies (hd_minus_ld) --
    handled by the caller, not here."""
    meta = [r[:n_meta] for r in rows]
    X = np.array([[float(v) if v is not None else np.nan for v in r[n_meta:]] for r in rows])
    return meta, X


def _drop_nan_rows(meta: list[tuple], X: np.ndarray) -> tuple[list[tuple], np.ndarray]:
    keep = ~np.isnan(X).any(axis=1)
    return [m for m, k in zip(meta, keep) if k], X[keep]


# ---------------------------------------------------------------------------
# Hand-built expected-sign vectors, translated from 02a's shape table onto the
# real features above. +1 = expect this feature above the position-group mean,
# -1 = below, 0 = no strong prior either way. Judgment calls, not a fit --
# the point is to propose a label per empirical cluster, not to prove one.
# ---------------------------------------------------------------------------

FORWARD_ARCHETYPE_SIGNS = {
    # [shots60, goals60, pa60, sa60, sh_pct, hd_share, corsi, hits60, pim60, tk60, gv60, faceoff_pct, onice_against60]
    "Dynamic Playmaker":   [1, 1, 1, 1, 0, 0, 1, -1, 0, 0, 0, 0, 1],
    "Cerebral Playmaker":  [0, 0, 1, 1, 0, 0, 1, -1, -1, 0, -1, 1, 0],
    "Sniper":              [1, 1, 0, -1, 1, 1, 0, 0, 0, 0, 0, -1, 1],
    "Power Forward":       [1, 1, 0, 0, 0, 1, 0, 1, 1, 0, 0, 0, 0],
    "Elite Two-Way":       [1, 1, 1, 1, 0, 0, 1, 0, -1, 1, -1, 1, -1],
    "Matchup Forward":     [-1, -1, -1, -1, 0, -1, 0, 1, 0, 1, 0, 1, -1],
    "Net-Front Grinder":   [0, 1, -1, 0, 0, 1, -1, 1, 0, 0, 0, 0, 0],
    "Grinder":             [-1, -1, -1, -1, 0, 0, 0, 1, 1, 0, 0, 0, 0],
    "Speed Checker":       [-1, -1, -1, 0, 0, 0, 1, 1, 0, 1, 0, 0, -1],
    "Agitator":            [0, 0, 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, 0],
    "Enforcer":            [-1, -1, -1, -1, -1, -1, -1, 1, 1, -1, 1, -1, 1],
}
D_ARCHETYPE_SIGNS = {
    # [shots60, goals60, pa60, sa60, corsi, hits60, blocked60, pim60, tk60, gv60, onice_against60, shotattempts60]
    "Offensive Rover":        [1, 1, 1, 1, 1, -1, -1, 0, 0, 0, 1, 1],
    "Puck-Mover":             [0, 0, 1, 1, 1, -1, -1, 0, 0, -1, 0, 0],
    "Point Shooter":          [1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1],
    "Two-Way D":              [1, 1, 1, 1, 1, 0, 1, 0, 1, -1, -1, 0],
    "Shutdown D":             [-1, -1, 0, -1, -1, 1, 1, 0, 0, 0, -1, -1],
    "Physical Stay-at-Home":  [-1, -1, -1, -1, -1, 1, 1, 1, 0, 1, 0, -1],
}
# Positional/Athletic are signed; Hybrid is scored by proximity to 0 instead
# (see assign_clusters) since "balanced, no strong signature" has no sign
# vector of its own.
GOALIE_ARCHETYPE_SIGNS = {
    # [save_pct, ld_save_pct, hd_save_pct, hd_minus_ld, rebound_rate, freeze_rate, play_stopped_rate]
    "Positional": [0, 0, 0, -1, -1, 1, 1],
    "Athletic":   [0, 0, 0, 1, 1, -1, -1],
}
GOALIE_HYBRID_LABEL = "Hybrid"


def assign_clusters(centroids_z: np.ndarray, feature_names: list[str], signs: dict[str, list[int]],
                     neutral_label: str | None = None) -> dict[int, dict]:
    """Greedy one-to-one matching: repeatedly take the best remaining
    (cluster, archetype) cosine-similarity pair. `neutral_label` (goalies'
    "Hybrid") is scored by negative total |z| instead of cosine similarity
    (cosine is undefined against an all-zero vector) and competes in the same
    greedy pool using that score, min-max normalized onto the same scale as
    the cosine scores so it isn't just always picked first or last."""
    labels = list(signs.keys()) + ([neutral_label] if neutral_label else [])
    n_clusters = centroids_z.shape[0]
    scores = np.zeros((n_clusters, len(labels)))
    for j, label in enumerate(labels):
        if label == neutral_label:
            dev = -np.abs(centroids_z).sum(axis=1)
            lo, hi = dev.min(), dev.max()
            scores[:, j] = (dev - lo) / (hi - lo) if hi > lo else 0.0
        else:
            v = np.array(signs[label], dtype=float)
            vnorm = v / (np.linalg.norm(v) or 1.0)
            for i in range(n_clusters):
                c = centroids_z[i]
                cnorm = c / (np.linalg.norm(c) or 1.0)
                scores[i, j] = float(np.dot(cnorm, vnorm))

    remaining_rows = set(range(n_clusters))
    remaining_cols = set(range(len(labels)))
    assignment: dict[int, dict] = {}
    pairs = sorted(
        ((scores[i, j], i, j) for i in remaining_rows for j in remaining_cols),
        key=lambda t: -t[0],
    )
    for score, i, j in pairs:
        if i not in remaining_rows or j not in remaining_cols:
            continue
        assignment[i] = {"label": labels[j], "score": round(score, 4)}
        remaining_rows.discard(i)
        remaining_cols.discard(j)
    return assignment


# ---------------------------------------------------------------------------
# Fit + apply
# ---------------------------------------------------------------------------

def _fit_group(con, sql: str, feature_names: list[str], n_meta: int, n_components: int,
                min_games: int, min_icetime: float) -> dict:
    rows = []
    for season in SEASONS:
        rows.extend(_fetch(con, sql, season, min_games, min_icetime))
    meta, X = _rows_to_matrix(rows, n_meta)
    meta, X = _drop_nan_rows(meta, X)

    mean, std = X.mean(axis=0), X.std(axis=0)
    std[std == 0] = 1.0
    Xz = (X - mean) / std

    gmm = GaussianMixture(n_components=n_components, covariance_type="diag",
                           random_state=RANDOM_STATE, n_init=5)
    gmm.fit(Xz)
    proba = gmm.predict_proba(Xz)
    dominant = proba.argmax(axis=1)

    return {
        "meta": meta, "X": X, "Xz": Xz, "proba": proba, "dominant": dominant,
        "mean": mean, "std": std, "gmm": gmm, "feature_names": feature_names,
        "n_rows": len(meta),
    }


def _cluster_centroids_z(fit: dict, n_components: int) -> np.ndarray:
    out = np.zeros((n_components, len(fit["feature_names"])))
    for k in range(n_components):
        mask = fit["dominant"] == k
        out[k] = fit["Xz"][mask].mean(axis=0) if mask.any() else 0.0
    return out


def _apply_to_current(con, sql: str, fit: dict, season: str, min_games: int, min_icetime: float, n_meta: int) -> dict:
    rows = _fetch(con, sql, season, min_games, min_icetime)
    meta, X = _rows_to_matrix(rows, n_meta)
    meta, X = _drop_nan_rows(meta, X)
    if not meta:
        return {"meta": [], "proba": np.zeros((0, fit["gmm"].n_components)), "dominant": np.array([], dtype=int)}
    Xz = (X - fit["mean"]) / fit["std"]
    proba = fit["gmm"].predict_proba(Xz)
    return {"meta": meta, "proba": proba, "dominant": proba.argmax(axis=1)}


def run_group(con, group: str, sql: str, feature_names: list[str], n_meta: int, n_components: int,
              min_games: int, min_icetime: float, cur_min_games: int, cur_min_icetime: float,
              signs: dict, neutral_label: str | None = None, fight_rates: dict[str, float] | None = None) -> dict:
    fit = _fit_group(con, sql, feature_names, n_meta, n_components, min_games, min_icetime)
    centroids_z = _cluster_centroids_z(fit, n_components)
    assignment = assign_clusters(centroids_z, feature_names, signs, neutral_label)
    fight_rates = fight_rates or {}

    def label_for(player_id: str, cluster_k: int) -> str:
        return gate_enforcer_label(assignment[cluster_k]["label"], player_id, fight_rates)

    # Fallback pass on the most recent *completed* season first (full-sample
    # thresholds), then overlay the current season on top wherever a player
    # has enough 2026-27 games -- keeps a classification for players who
    # haven't played enough yet this season instead of leaving them unclassified.
    fallback = _apply_to_current(con, sql, fit, SEASONS[-1], min_games, min_icetime, n_meta)
    current = _apply_to_current(con, sql, fit, CURRENT_SEASON, cur_min_games, cur_min_icetime, n_meta)

    # cluster summary: size, label, match score, centroid in both z-space and
    # original units (for human sanity-checking against 02a's qualitative table).
    # For the cluster the greedy match calls "Enforcer", also report what share
    # of its own members actually clear the real fighting-rate gate -- the gap
    # between this and 100% is exactly why the per-player shares below differ
    # from this cluster's raw size (see gate_enforcer_label).
    cluster_summaries = []
    for k in range(n_components):
        mask = fit["dominant"] == k
        n = int(mask.sum())
        centroid_orig = fit["X"][mask].mean(axis=0).tolist() if n else [None] * len(feature_names)
        summary = {
            "cluster": k,
            "label": assignment[k]["label"],
            "match_score": assignment[k]["score"],
            "n_player_seasons": n,
            "share_of_group": round(n / fit["n_rows"], 4) if fit["n_rows"] else None,
            "centroid_z": {f: round(float(z), 3) for f, z in zip(feature_names, centroids_z[k])},
            "centroid_original_units": {f: (round(v, 3) if v is not None else None) for f, v in zip(feature_names, centroid_orig)},
        }
        if assignment[k]["label"] == "Enforcer" and n:
            members = [str(fit["meta"][i][0]) for i in range(fit["n_rows"]) if fit["dominant"][i] == k]
            n_passing = sum(1 for pid in members if fight_rates.get(pid, 0.0) >= ENFORCER_FIGHT_RATE_THRESHOLD)
            summary["enforcer_gate_passed_share"] = round(n_passing / n, 4)
        cluster_summaries.append(summary)

    # real dominant-archetype share by position (only meaningful for forwards, C vs W)
    share_by_position: dict[str, dict[str, float]] = {}
    if group == "F":  # forwards carry a position column at meta index 2
        for pos_group, positions in (("C", ("C",)), ("W", ("L", "R"))):
            idx = [i for i, m in enumerate(fit["meta"]) if m[2] in positions]
            if not idx:
                continue
            counts: dict[str, int] = {}
            for i in idx:
                label = label_for(str(fit["meta"][i][0]), fit["dominant"][i])
                counts[label] = counts.get(label, 0) + 1
            share_by_position[pos_group] = {lbl: round(c / len(idx), 4) for lbl, c in counts.items()}
    elif group == "D":
        counts: dict[str, int] = {}
        for i in range(fit["n_rows"]):
            label = assignment[fit["dominant"][i]]["label"]
            counts[label] = counts.get(label, 0) + 1
        share_by_position["D"] = {lbl: round(c / fit["n_rows"], 4) for lbl, c in counts.items()} if fit["n_rows"] else {}
    elif group == "G":
        counts = {}
        for i in range(fit["n_rows"]):
            label = assignment[fit["dominant"][i]]["label"]
            counts[label] = counts.get(label, 0) + 1
        share_by_position["G"] = {lbl: round(c / fit["n_rows"], 4) for lbl, c in counts.items()} if fit["n_rows"] else {}

    # Player assignments keyed by player_id -- for roster_templates.py /
    # prospect_pools.py to join on. Fallback (2025-26) assignments first,
    # current-season (2026-27) overlaid on top wherever available.
    def _assignments_from(result: dict) -> dict[str, dict]:
        out: dict[str, dict] = {}
        for i, m in enumerate(result["meta"]):
            player_id = str(m[0])
            proba_row = result["proba"][i]
            order = np.argsort(-proba_row)
            dom_k, sec_k = order[0], order[1] if len(order) > 1 else order[0]
            dom_w, sec_w = float(proba_row[dom_k]), float(proba_row[sec_k])
            total = dom_w + sec_w or 1.0
            out[player_id] = {
                "season": m[1],
                "dominant": label_for(player_id, dom_k),
                "dominant_weight": round(dom_w / total, 4),
                "secondary": label_for(player_id, sec_k),
                "secondary_weight": round(sec_w / total, 4),
            }
        return out

    current_assignments = _assignments_from(fallback)
    current_assignments.update(_assignments_from(current))

    return {
        "n_components": n_components,
        "n_player_seasons_fit": fit["n_rows"],
        "clusters": cluster_summaries,
        "real_dominant_archetype_share_by_position": share_by_position,
        "current_season_player_assignments": current_assignments,
        "n_current_season_players_classified": len(current_assignments),
    }


def compute_all() -> dict:
    con = open_con([
        "moneypuck_seasonsummary_skaters", "moneypuck_seasonsummary_goalies",
        "events", "games", "player_game_stats",
    ])
    fight_rates = fighting_rate_by_player(con)
    # hd_minus_ld needs ld computed first; do it as a post-step on the goalie SQL result
    # by adding the column directly in SQL instead (simpler than patching after fetch).
    goalie_sql = GOALIE_SQL.replace(
        "CASE WHEN ongoal > 0 THEN rebounds / ongoal END AS rebound_rate,",
        "CASE WHEN highDangerShots > 0 AND lowDangerShots > 0 "
        "THEN (1 - highDangerGoals / highDangerShots) - (1 - lowDangerGoals / lowDangerShots) END AS hd_minus_ld,\n"
        "        CASE WHEN ongoal > 0 THEN rebounds / ongoal END AS rebound_rate,",
    )

    out = {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "seasons_fit": SEASONS,
        "current_season_applied": CURRENT_SEASON,
        "method": "GaussianMixture(covariance_type='diag'), standardized per-60 features, "
                  "cluster count = authored archetype count per group (02); cluster-to-archetype "
                  "labels assigned by greedy cosine-similarity match against hand-built expected-sign "
                  "vectors (judgment calls, see archetypes.py docstring) -- not a statistical proof.",
        "enforcer_fight_rate_threshold": ENFORCER_FIGHT_RATE_THRESHOLD,
        "forwards": run_group(
            con, "F", FORWARD_SQL, FORWARD_FEATURES, 5, 11,
            FWD_MIN_GAMES, FWD_MIN_ICETIME, CURRENT_FWD_MIN_GAMES, CURRENT_FWD_MIN_ICETIME,
            FORWARD_ARCHETYPE_SIGNS, fight_rates=fight_rates,
        ),
        "defense": run_group(
            con, "D", D_SQL, D_FEATURES, 5, 6,
            D_MIN_GAMES, D_MIN_ICETIME, CURRENT_D_MIN_GAMES, CURRENT_D_MIN_ICETIME,
            D_ARCHETYPE_SIGNS,
        ),
        "goalies": run_group(
            con, "G", goalie_sql, GOALIE_FEATURES, 4, 3,
            G_MIN_GAMES, G_MIN_ICETIME, CURRENT_G_MIN_GAMES, CURRENT_G_MIN_ICETIME,
            GOALIE_ARCHETYPE_SIGNS, neutral_label=GOALIE_HYBRID_LABEL,
        ),
    }
    con.close()
    return out


def write_json(data: dict) -> None:
    out = config.PARAMS_DIR / "archetype_clusters.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    with open(out, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2, default=str)


AUTHORED_PCT = {
    # Final v2-informed shares, 2026-12-16 (D2d review part A + v2 review):
    # a partial move toward real data where v1 (per-60) and v2 (composition)
    # clustering agreed, authored where they disagreed or style isn't
    # observable (Speed Checker, Net-Front Grinder, Elite Two-Way, Two-Way D,
    # all goalies). See docs/02's archetype tables and
    # docs/reports/d2d-archetypes-v2.md.
    "forwards": {
        "C": {"Dynamic Playmaker": 8, "Cerebral Playmaker": 16.5, "Sniper": 4, "Power Forward": 10,
              "Elite Two-Way": 10, "Matchup Forward": 18, "Net-Front Grinder": 3, "Grinder": 15,
              "Speed Checker": 10, "Agitator": 5, "Enforcer": 0.5},
        "W": {"Dynamic Playmaker": 8, "Cerebral Playmaker": 10, "Sniper": 11, "Power Forward": 14,
              "Elite Two-Way": 8, "Matchup Forward": 9, "Net-Front Grinder": 11, "Grinder": 12.5,
              "Speed Checker": 11, "Agitator": 5, "Enforcer": 0.5},
    },
    "defense": {"D": {"Offensive Rover": 8, "Puck-Mover": 20, "Point Shooter": 10, "Two-Way D": 20,
                      "Shutdown D": 22, "Physical Stay-at-Home": 20}},
    "goalies": {"G": {"Positional": 35, "Athletic": 20, "Hybrid": 45}},
}


def _cluster_table_lines(group_data: dict) -> list[str]:
    lines = ["| Cluster | Label (best guess) | Match score | n player-seasons | Share of group | Real-fighter gate |",
             "|---|---|---|---|---|---|"]
    for c in sorted(group_data["clusters"], key=lambda c: -c["n_player_seasons"]):
        gate = f"{c['enforcer_gate_passed_share']:.1%} pass" if "enforcer_gate_passed_share" in c else "-"
        lines.append(
            f"| {c['cluster']} | {c['label']} | {c['match_score']:.3f} | "
            f"{c['n_player_seasons']} | {c['share_of_group']:.3f} | {gate} |"
        )
    return lines


WEAK_MATCH_THRESHOLD = 0.3
SHARE_MISMATCH_PP = 5.0  # percentage points


def _weak_match_flags(group_data: dict) -> list[str]:
    weak = [c for c in group_data["clusters"] if c["match_score"] < WEAK_MATCH_THRESHOLD]
    if not weak:
        return []
    return [
        f"**Flag -- weak/negative match (score < {WEAK_MATCH_THRESHOLD}):** cluster {c['cluster']} "
        f"best-guessed as '{c['label']}' at score {c['match_score']:.3f} -- the empirical shape doesn't "
        f"clearly resemble this archetype's hand-built sign vector; treat the label as a placeholder."
        for c in weak
    ]


def _share_mismatch_flags(group_data: dict, authored: dict) -> list[str]:
    flags = []
    for pos, shares in group_data["real_dominant_archetype_share_by_position"].items():
        for a, auth_pct in authored.get(pos, {}).items():
            real_pct = shares.get(a, 0.0) * 100
            diff = real_pct - auth_pct
            if abs(diff) > SHARE_MISMATCH_PP:
                direction = "over" if diff > 0 else "under"
                flags.append(
                    f"**Flag -- share mismatch:** {pos}/{a}: clustering finds {real_pct:.1f}% vs "
                    f"02's authored {auth_pct}% ({direction}-represented by {abs(diff):.1f}pp)."
                )
    return flags


def _flag_block(flags: list[str]) -> list[str]:
    """Blank line + bullet-prefixed flags, or [] if there's nothing to flag --
    keeps consecutive flag lines from collapsing into one CommonMark paragraph."""
    return ["", *(f"- {f}" for f in flags)] if flags else []


def _share_table_lines(group_data: dict, authored: dict) -> list[str]:
    lines = ["| Position | Archetype | Real share (clustering) | Authored share (02) |", "|---|---|---|---|"]
    for pos, shares in group_data["real_dominant_archetype_share_by_position"].items():
        archetypes = sorted(set(shares) | set(authored.get(pos, {})))
        for a in archetypes:
            real = shares.get(a)
            auth = authored.get(pos, {}).get(a)
            real_s = f"{real:.3f}" if real is not None else "-"
            auth_s = f"{auth}%" if auth is not None else "-"
            lines.append(f"| {pos} | {a} | {real_s} | {auth_s} |")
    return lines


def write_report(data: dict) -> None:
    lines = [
        "# D2d archetype clustering report",
        "",
        f"Generated {data['generated_at']}. Fit on seasons: {', '.join(data['seasons_fit'])}.",
        f"Applied (transform only) to {data['current_season_applied']} for current-roster assignments,",
        f"falling back to {data['seasons_fit'][-1]} (full-sample thresholds) for anyone with too few",
        f"{data['current_season_applied']} games so far -- the counts below are the merged total.",
        "",
        data["method"],
        "",
        "**Read this as a discovery/sanity-check tool, not ground truth** -- cluster-to-archetype labels",
        "are a judgment call (greedy cosine match against a hand-built sign vector translated from 02a),",
        "not a statistical proof. Low match scores or two clusters claiming the same label are flagged",
        "below for review, per the task.",
        "",
        "## Forwards (C+W shared pool, 11 clusters)",
        "",
        f"Fit on {data['forwards']['n_player_seasons_fit']} player-seasons "
        f"(>= {FWD_MIN_GAMES} GP, >= {FWD_MIN_ICETIME/60:.0f} min). "
        f"{data['forwards']['n_current_season_players_classified']} current-season players classified.",
        "",
        f"**Enforcer gate (D2d review fix):** the cluster the greedy match calls 'Enforcer' also matches",
        "ordinary low-skill physical grinders -- real per-player fighting-major rates (events/",
        "player_game_stats, completed seasons) now gate the label. A player only keeps 'Enforcer' "
        f"(dominant or secondary) if his own fights/game is >= {data['enforcer_fight_rate_threshold']} "
        f"(>= {FIGHT_RATE_MIN_GAMES} GP required to trust the rate at all); everyone else the cluster",
        "would have called Enforcer is relabeled Grinder instead. The cluster table's 'Real-fighter gate'",
        "column shows what share of each Enforcer-matched cluster's own members actually clear this bar.",
        "",
    ]
    lines += _cluster_table_lines(data["forwards"])
    labels = [c["label"] for c in data["forwards"]["clusters"]]
    dupes = {l for l in labels if labels.count(l) > 1}
    unclaimed = set(FORWARD_ARCHETYPE_SIGNS) - set(labels)
    struct_flags = []
    if dupes:
        struct_flags.append(f"**Flag -- duplicate label assignment:** {sorted(dupes)}")
    if unclaimed:
        struct_flags.append(f"**Flag -- authored archetype with no matching cluster:** {sorted(unclaimed)}")
    lines += _flag_block(struct_flags)
    lines += _flag_block(_weak_match_flags(data["forwards"]))
    lines += [
        "",
        "### Real dominant-archetype share by position vs. 02's starting percentages",
        "",
    ]
    lines += _share_table_lines(data["forwards"], AUTHORED_PCT["forwards"])
    lines += _flag_block(_share_mismatch_flags(data["forwards"], AUTHORED_PCT["forwards"]))

    lines += [
        "",
        "## Defense (6 clusters)",
        "",
        f"Fit on {data['defense']['n_player_seasons_fit']} player-seasons "
        f"(>= {D_MIN_GAMES} GP, >= {D_MIN_ICETIME/60:.0f} min). "
        f"{data['defense']['n_current_season_players_classified']} current-season players classified.",
        "",
    ]
    lines += _cluster_table_lines(data["defense"])
    labels = [c["label"] for c in data["defense"]["clusters"]]
    dupes = {l for l in labels if labels.count(l) > 1}
    unclaimed = set(D_ARCHETYPE_SIGNS) - set(labels)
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
        "## Goalies (3 clusters: Positional / Athletic / Hybrid)",
        "",
        f"Fit on {data['goalies']['n_player_seasons_fit']} goalie-seasons "
        f"(>= {G_MIN_GAMES} GP, >= {G_MIN_ICETIME/60:.0f} min). "
        f"{data['goalies']['n_current_season_players_classified']} current-season goalies classified.",
        "",
        "_Goalie sample is much smaller than skaters -- treat this one as more exploratory than the",
        "forward/D clustering above._",
        "",
    ]
    lines += _cluster_table_lines(data["goalies"])
    lines += _flag_block(_weak_match_flags(data["goalies"]))
    lines += ["", "### Real dominant-archetype share vs. 02's starting percentages", ""]
    lines += _share_table_lines(data["goalies"], AUTHORED_PCT["goalies"])
    lines += _flag_block(_share_mismatch_flags(data["goalies"], AUTHORED_PCT["goalies"]))

    lines += [
        "",
        "## Limitations / documented simplifications",
        "",
        "- **No direct measurement of most rating dimensions** (agility, vision, poise, hockey sense).",
        "  Every feature here is a real per-60 rate or percentage standing in for a 02a shape dimension --",
        "  the sign vectors in `archetypes.py` are my translation, not a fitted relationship.",
        "- **Quality still leaks into shape.** A great player tends to score positively on several features",
        "  at once (e.g. Two-Way D and Offensive Rover both want +corsi/+points), which can pull two",
        "  different authored archetypes toward the same empirical cluster region. Flagged per-group above",
        "  when it produces a duplicate/unclaimed label, but a clean match score doesn't rule it out either.",
        "- **Centers vs wingers are clustered together** (per 02, same archetype pool) -- the position split",
        "  only shows up in the *share by position* breakdown, not in the clustering itself.",
        "- **Goalie features are ratios chosen to resist pure quality** (e.g. hd_minus_ld is a difference,",
        "  not a level) but a goalie having simply a great season everywhere still isn't fully separable",
        "  from a goalie whose shape is truly balanced (Hybrid) -- see the neutral-label note in",
        "  `assign_clusters`.",
        "- **Current-season (2026-27) assignments use partial-season data** (lower GP/icetime floor) and",
        "  are a transform through the already-fit model, not a refit -- naturally noisier than the",
        "  completed-season clustering itself.",
    ]
    out = config.REPORTS_DIR / "d2d-archetypes.md"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> None:
    data = compute_all()
    write_json(data)
    write_report(data)
    print("archetypes: wrote params/fitted/archetype_clusters.json and docs/reports/d2d-archetypes.md")


if __name__ == "__main__":
    main()
