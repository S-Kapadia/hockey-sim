"""D2d item 2 (archetype discovery), rebuilt 2026-12-19 per the sixth review:
authored recipes replace clustering entirely for forwards/D.

**Why clustering is gone:** the fifth review's diagnostic found the
composition-ratio clustering had two root problems no amount of prior
calibration could fix:
- `shots_per_point` conflated shooting efficiency with playmaking share (both
  push it the same direction), so it couldn't actually separate Snipers from
  playmakers -- Matthews and Ovechkin, both historically elite high-percentage
  shooters, read as BELOW-average on it.
- `Shutdown D` and `Physical Stay-at-Home`'s sign vectors agreed in direction
  on 8 of 9 features, differing only on point_shot_share -- clustering
  couldn't tell them apart (Shutdown D's Hungarian match score was 0.125),
  which is why a positional, low-hit shutdown D like Slavin never matched it.
- The "current season" row used for classification had NO multi-season
  blending at all (unlike roster_templates.py's tier proxy, which already
  solved this exact problem) -- a player's thin, noisy partial-2026-27 sample
  could outweigh his real established profile.

**What this module does now:**
- **Multi-season feature blending** -- identical mechanism to
  roster_templates.py's tier proxy: up to 3 of a player's most recent
  seasons, 50/30/20 by recency, with the current (partial) season's nominal
  weight scaled by how much of the season has actually happened
  (`CURRENT_SEASON_PROGRESS_FRACTION`) and the rest renormalized up. Reuses
  that module's `_select_recency_seasons`/`_recency_weights` directly rather
  than reimplementing it.
- **Authored per-archetype recipes** (`params/authored/archetype_recipes.toml`):
  each archetype is a hand-written weight over the composition features
  (z-scored within position against the current roster), not a discovered
  cluster. `score = sum(weight[f] * z[f])`. Recipes explicitly separate
  Shutdown D (low hits, high PK, D-zone-heavy, high takeaways, low
  giveaways) from Physical Stay-at-Home (high hits, high blocks, low
  offense) -- the exact pair clustering couldn't tell apart.
- **Fixed features**: `shots_per_point` dropped; `shot_share` added
  (individual shots / on-ice team shots for -- isolates shot-volume
  involvement from playmaking, unlike the old ratio); `takeaways60` and
  `giveaways60` restored (available in the data, used by the original per-60
  clustering, dropped by the v2 composition rewrite); `dzone_share` added
  for D (derived from the same zone-start columns as `ozone_share`).
- Scores are softmaxed into a distribution, given a LIGHT, report-only nudge
  toward doc 02's authored shares (not enforced -- `CALIBRATION_TOLERANCE_PP`
  is purely a reporting threshold now), temperature-softened, and the top 2
  become dominant/secondary.
- `params/authored/archetype_overrides.toml` -- hand-picked corrections,
  matched by player_id, same pattern as `tier_overrides.toml`.
- Goalies and the missing-skater fallback are UNCHANGED from the fifth
  review: goalies are quota-exact against `archetype_shares.toml`'s [G]
  shares ranked by a height tilt; missing skaters sample from their
  position's share in the same file.

The Enforcer real-fighting-rate gate (events/player_game_stats) is unchanged.

Source: moneypuck_seasonsummary_skaters + moneypuck_shots (situation='all'
unless noted). No GMM fit step exists anymore -- every current-roster
player's blended features are z-scored directly against the current roster's
own population at their position, then scored against the authored recipes.

Run: python -m fits.archetypes
Writes params/fitted/archetype_clusters.json and docs/reports/d2d-archetypes.md.
"""
from __future__ import annotations

import bisect
import hashlib
import json
import random
import tomllib
from datetime import datetime, timezone

import numpy as np
from scipy.optimize import linear_sum_assignment

from . import config
from ._dbutil import open_con
from .roster_templates import CURRENT_SEASON_PROGRESS_FRACTION, RECENCY_ORDER, _recency_weights, _select_recency_seasons

SEASONS = config.SEASONS
SEASONS_SQL = "(" + ",".join(f"'{s}'" for s in SEASONS) + ")"
CURRENT_SEASON = config.CURRENT_SEASON

# ---------------------------------------------------------------------------
# Enforcer real-fighting-rate gate (unchanged from the original clustering):
# the empirical cluster that best-matches "Enforcer" also matches ordinary
# low-skill physical grinders, so the label only sticks for players with a
# real fighting-major record.
# ---------------------------------------------------------------------------
ENFORCER_FIGHT_RATE_THRESHOLD = 0.10
FIGHT_RATE_MIN_GAMES = 20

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
    if label != "Enforcer":
        return label
    return "Enforcer" if fight_rates.get(player_id, 0.0) >= ENFORCER_FIGHT_RATE_THRESHOLD else "Grinder"


# ---------------------------------------------------------------------------
# Composition/ratio features (2026-12-19 sixth review): shots_per_point
# dropped (conflated shooting efficiency with playmaking share), shot_share
# added (isolates shot-volume involvement), takeaways60/giveaways60 restored,
# dzone_share added for D.
# ---------------------------------------------------------------------------
FORWARD_FEATURES = ["goals_share", "a1_share", "shot_share", "hits60", "blocks60",
                     "pk_share", "faceoff_share", "ozone_share", "takeaways60", "giveaways60"]
D_FEATURES = ["goals_share", "a1_share", "shot_share", "hits60", "blocks60", "pk_share",
              "ozone_share", "dzone_share", "pp_share", "point_shot_share", "takeaways60", "giveaways60"]

POINT_SHOT_DISTANCE_FT = 50  # ~75th-percentile+ shot distance; blue-line-area shots
MIN_SEASON_GAMES = 5  # per-season admission floor -- a 1-2 game callup's ratios are pure noise

FORWARD_ALL_SQL = """
    SELECT playerId, season, position, games_played, icetime,
        I_F_points, I_F_goals, I_F_primaryAssists, I_F_secondaryAssists,
        I_F_shotsOnGoal, OnIce_F_shotsOnGoal, I_F_hits, shotsBlockedByPlayer,
        faceoffsWon, faceoffsLost,
        I_F_oZoneShiftStarts, I_F_dZoneShiftStarts, I_F_neutralZoneShiftStarts,
        I_F_takeaways, I_F_giveaways
    FROM moneypuck_seasonsummary_skaters
    WHERE situation = 'all' AND season = ? AND position IN ('C', 'L', 'R')
      AND games_played >= ? AND I_F_points >= 1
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


def fetch_pk_icetime(con, seasons: list[str]) -> dict[tuple, float]:
    out = {}
    for season in seasons:
        for pid, s, icetime in con.execute(PK_ICETIME_SQL, [season]).fetchall():
            out[(pid, s)] = icetime or 0.0
    return out


def fetch_pp_points(con, seasons: list[str]) -> dict[tuple, float]:
    out = {}
    for season in seasons:
        for pid, s, pts in con.execute(PP_POINTS_SQL, [season]).fetchall():
            out[(pid, s)] = pts or 0.0
    return out


def fetch_point_shot_share(con, seasons: list[str]) -> dict[tuple, float]:
    out = {}
    for season in seasons:
        for pid, s, point_shots, total in con.execute(POINT_SHOT_SQL, [season]).fetchall():
            out[(pid, s)] = (point_shots / total) if total else 0.0
    return out


def _build_season_rows(con, sql: str, seasons: list[str]) -> list[tuple]:
    rows = []
    for season in seasons:
        rows.extend(con.execute(sql, [season, MIN_SEASON_GAMES]).fetchall())
    return rows


def build_forward_seasons(con) -> dict[str, dict[str, dict]]:
    """pid -> {season -> per-season ratio dict} for every qualifying
    (player, season) row across the full recency window (current + last 3
    completed) -- NOT yet blended across seasons (see `blend_player_features`
    for that step)."""
    rows = _build_season_rows(con, FORWARD_ALL_SQL, RECENCY_ORDER)
    pk_icetime = fetch_pk_icetime(con, RECENCY_ORDER)
    out: dict[str, dict[str, dict]] = {}
    for (pid, season, position, gp, icetime, points, goals, pa, sa, shots, onice_shots, hits,
         blocks, fo_won, fo_lost, ozone, dzone, nzone, tk, gv) in rows:
        a1_denom = (pa or 0) + (sa or 0)
        zone_denom = (ozone or 0) + (dzone or 0) + (nzone or 0)
        fo_denom = (fo_won or 0) + (fo_lost or 0)
        out.setdefault(str(pid), {})[season] = {
            "position": position, "games_played": gp,
            "goals_share": goals / points,
            "a1_share": (pa / a1_denom) if a1_denom else 0.5,
            "shot_share": (shots / onice_shots) if onice_shots else 0.0,
            "hits60": hits / icetime * 3600 if icetime else 0.0,
            "blocks60": blocks / icetime * 3600 if icetime else 0.0,
            "pk_share": pk_icetime.get((pid, season), 0.0) / icetime if icetime else 0.0,
            "faceoff_share": (fo_won / fo_denom) if fo_denom else 0.0,
            "ozone_share": (ozone / zone_denom) if zone_denom else 0.5,
            "takeaways60": tk / icetime * 3600 if icetime else 0.0,
            "giveaways60": gv / icetime * 3600 if icetime else 0.0,
        }
    return out


def build_d_seasons(con) -> dict[str, dict[str, dict]]:
    rows = _build_season_rows(con, D_ALL_SQL, RECENCY_ORDER)
    pk_icetime = fetch_pk_icetime(con, RECENCY_ORDER)
    pp_points = fetch_pp_points(con, RECENCY_ORDER)
    point_shot_share = fetch_point_shot_share(con, RECENCY_ORDER)
    out: dict[str, dict[str, dict]] = {}
    for (pid, season, position, gp, icetime, points, goals, pa, sa, shots, onice_shots, hits,
         blocks, fo_won, fo_lost, ozone, dzone, nzone, tk, gv) in rows:
        a1_denom = (pa or 0) + (sa or 0)
        zone_denom = (ozone or 0) + (dzone or 0) + (nzone or 0)
        out.setdefault(str(pid), {})[season] = {
            "position": position, "games_played": gp,
            "goals_share": goals / points,
            "a1_share": (pa / a1_denom) if a1_denom else 0.5,
            "shot_share": (shots / onice_shots) if onice_shots else 0.0,
            "hits60": hits / icetime * 3600 if icetime else 0.0,
            "blocks60": blocks / icetime * 3600 if icetime else 0.0,
            "pk_share": pk_icetime.get((pid, season), 0.0) / icetime if icetime else 0.0,
            "ozone_share": (ozone / zone_denom) if zone_denom else 0.5,
            "dzone_share": (dzone / zone_denom) if zone_denom else 0.5,
            "pp_share": pp_points.get((pid, season), 0.0) / points,
            "point_shot_share": point_shot_share.get((pid, season), 0.0),
            "takeaways60": tk / icetime * 3600 if icetime else 0.0,
            "giveaways60": gv / icetime * 3600 if icetime else 0.0,
        }
    return out


def blend_player_features(seasons_data: dict[str, dict], feature_names: list[str]) -> dict | None:
    """Multi-season blend -- the SAME mechanism as roster_templates.py's
    tier proxy (imported directly, not reimplemented): up to 3 of the
    player's most recent seasons, 50/30/20 by recency, current season's
    nominal weight scaled by how much of it has actually happened and the
    rest renormalized up. Returns None if the player has no qualifying
    season at all in the window."""
    chosen = _select_recency_seasons(seasons_data)
    if not chosen:
        return None
    weights = _recency_weights(chosen)
    blended = {f: 0.0 for f in feature_names}
    total_gp = 0
    for season, w in zip(chosen, weights):
        s = seasons_data[season]
        total_gp += s["games_played"]
        for f in feature_names:
            blended[f] += w * s[f]
    latest = seasons_data[chosen[0]]
    return {"features": blended, "position": latest["position"], "games_played": total_gp,
            "production_season": chosen[0]}


# ---------------------------------------------------------------------------
# Scoring: authored recipes replace clustering entirely.
# ---------------------------------------------------------------------------

def load_archetype_recipes() -> dict:
    path = config.REPO_ROOT / "params" / "authored" / "archetype_recipes.toml"
    with open(path, "rb") as f:
        return tomllib.load(f)


def load_archetype_overrides(path=None) -> dict[str, dict]:
    """{player_id: {"dominant": str, "secondary": str | None, "note": str}}
    from archetype_overrides.toml -- matched strictly by player_id, same
    pattern as tier_overrides.toml. Missing file -> no overrides."""
    file_path = path or (config.REPO_ROOT / "params" / "authored" / "archetype_overrides.toml")
    if not file_path.exists():
        return {}
    with open(file_path, "rb") as f:
        doc = tomllib.load(f)
    out: dict[str, dict] = {}
    for entry in doc.get("override", []):
        pid = str(entry["player_id"])
        out[pid] = {
            "dominant": entry["dominant"], "secondary": entry.get("secondary"), "note": entry.get("note", ""),
        }
    return out


BLEND_TEMPERATURE = 0.35
CALIBRATION_TOLERANCE_PP = 10.0  # reporting only -- see module docstring
NUDGE_STRENGTH = 0.35  # "light" -- see score_group
DOMINANT_AFFINITY_FLOOR = 0.15  # safety net; the nudge is light enough this rarely fires

AUTHORED_PCT = {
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


def _zscore_population(values: list[float]) -> tuple[float, float]:
    n = len(values)
    mean = sum(values) / n
    var = sum((v - mean) ** 2 for v in values) / n
    return mean, (var ** 0.5 or 1.0)


def score_group(con, build_seasons_fn, feature_names: list[str], recipes: dict[str, dict[str, float]],
                group_label: str, fight_rates: dict[str, float], overrides: dict[str, dict]) -> dict:
    """No GMM, no clustering -- every current-roster player's multi-season-
    blended features are z-scored against the current roster's own
    population at their position, scored against each archetype's authored
    recipe (weighted sum), softmaxed, given a LIGHT nudge toward doc 02's
    authored share (report-only tolerance, not enforced), temperature-
    softened, and the top 2 become dominant/secondary."""
    seasons_by_player = build_seasons_fn(con)
    blended: dict[str, dict] = {}
    for pid, seasons_data in seasons_by_player.items():
        b = blend_player_features(seasons_data, feature_names)
        if b is not None:
            blended[pid] = b

    if group_label == "F":
        position_groups = {"C": ("C",), "W": ("L", "R")}
        authored = AUTHORED_PCT["forwards"]
    else:
        position_groups = {"D": ("D",)}
        authored = AUTHORED_PCT["defense"]

    archetypes = list(recipes.keys())
    # Normalize each recipe's weight vector to unit L2 norm -- a raw (un-
    # normalized) dot product systematically favors recipes with either a
    # large summed weight magnitude (many features at +-1, e.g. Offensive
    # Rover) OR very few active features (e.g. Agitator, which needs only
    # hits60 to align to score respectably), regardless of real fit.
    # Verified broken: Agitator hit 28% of both C and W (target 5%) and
    # Offensive Rover hit 30% of D (target 8%) before this fix, purely from
    # scale, not signal. Normalizing makes this cosine similarity -- the
    # same fix the original Hungarian cluster-to-archetype match already
    # used for the same reason.
    recipe_vecs = {
        a: np.array([recipes[a].get(f, 0.0) for f in feature_names]) for a in archetypes
    }
    recipe_vecs = {a: v / (np.linalg.norm(v) or 1.0) for a, v in recipe_vecs.items()}

    assignments: dict[str, dict] = {}
    n_floor_fallback = 0

    for pos_key, positions in position_groups.items():
        pids = [pid for pid, b in blended.items() if b["position"] in positions]
        if not pids:
            continue

        # Z-score reference = this position's own current-roster population.
        stats = {f: _zscore_population([blended[pid]["features"][f] for pid in pids]) for f in feature_names}

        def zscore(pid: str) -> dict[str, float]:
            feats = blended[pid]["features"]
            return {f: (feats[f] - stats[f][0]) / stats[f][1] for f in feature_names}

        def raw_probs(pid: str) -> np.ndarray:
            z = zscore(pid)
            z_vec = np.array([z[f] for f in feature_names])
            # Optional per-archetype `bias` (default 0): added AFTER the
            # cosine-similarity score, a flat thumb on the scale for an
            # archetype that's structurally over/under-represented for
            # reasons no single feature weight fixes cleanly (2026-12-19
            # eighth review -- Offensive Rover).
            scores = np.array([
                float(recipe_vecs[a] @ z_vec) + recipes[a].get("bias", 0.0) for a in archetypes
            ])
            soft = np.exp(scores / BLEND_TEMPERATURE)
            return soft / soft.sum()

        # Pass 1: unnudged distribution, to measure what this scoring scheme
        # would naturally produce (the "old prior" for the nudge below).
        pass1 = {pid: raw_probs(pid) for pid in pids}
        natural_counts = np.zeros(len(archetypes))
        for pid in pids:
            natural_counts[int(np.argmax(pass1[pid]))] += 1
        empirical_prior = np.maximum(natural_counts / len(pids), 1e-4)
        new_prior = np.array([authored[pos_key].get(a, 0.0) / 100.0 for a in archetypes])
        new_prior = np.maximum(new_prior, 1e-4)

        # Pass 2: light nudge (NUDGE_STRENGTH << 1, unlike the fifth
        # review's full Bayes reweight) toward doc 02, then temperature
        # already baked into pass1's softmax -- nudge operates on the
        # probabilities directly, a mild multiplicative tilt, not a hard
        # recalibration.
        for pid in pids:
            p = pass1[pid]
            nudged = p * (new_prior / empirical_prior) ** NUDGE_STRENGTH
            nudged = nudged / nudged.sum()

            dom_i = int(np.argmax(nudged))
            used = nudged
            if nudged[dom_i] < DOMINANT_AFFINITY_FLOOR:
                dom_i = int(np.argmax(p))
                used = p
                n_floor_fallback += 1
            dom_label = gate_enforcer_label(archetypes[dom_i], pid, fight_rates)
            sec_i = _choose_distinct_secondary(
                archetypes, used, dom_i, dom_label,
                lambda label: gate_enforcer_label(label, pid, fight_rates),
            )
            dom_w, sec_w = float(used[dom_i]), float(used[sec_i])
            total = dom_w + sec_w or 1.0
            b = blended[pid]
            assignments[pid] = {
                "season": b["production_season"],
                "dominant": dom_label,
                "dominant_weight": round(dom_w / total, 4),
                "secondary": gate_enforcer_label(archetypes[sec_i], pid, fight_rates),
                "secondary_weight": round(sec_w / total, 4),
            }

    # Hand-picked overrides, applied last (same pattern as tier_overrides).
    # Weights are reset to a fixed, honest "confident override" split, not
    # left over from whatever label used to occupy that weight slot --
    # verified broken otherwise: Pastrnak's override reassigns secondary
    # from "Sniper" to "Dynamic Playmaker", but secondary_weight would have
    # stayed at the stale 0.0097 that belonged to the old "Sniper" entry.
    for pid, ov in overrides.items():
        if pid in assignments:
            assignments[pid]["dominant"] = ov["dominant"]
            has_secondary = bool(ov.get("secondary"))
            if has_secondary:
                assignments[pid]["secondary"] = ov["secondary"]
            assignments[pid]["dominant_weight"] = 1.0 if not has_secondary else 0.7
            assignments[pid]["secondary_weight"] = 0.0 if not has_secondary else 0.3
            assignments[pid]["override_note"] = ov.get("note", "")

    return {
        "current_season_player_assignments": assignments,
        "n_current_season_players_classified": len(assignments),
        "n_floor_fallback": n_floor_fallback,
    }


# ---------------------------------------------------------------------------
# Goalies: quota-exact against doc 02's [G] shares, ranked by a height tilt
# (UNCHANGED from the fifth review -- style isn't observable in goalie stats
# at all, so there's no real signal a quota could override).
# ---------------------------------------------------------------------------
GOALIE_SIZE_TILT_MAX_PP = 3.0  # "a few points max" per the review
GOALIE_WEIGHT_SHARPNESS = 3.2  # tuned so goalie dominant_weight median lands near 0.7


def load_archetype_shares() -> dict[str, dict[str, float]]:
    path = config.REPO_ROOT / "params" / "authored" / "archetype_shares.toml"
    with open(path, "rb") as f:
        return tomllib.load(f)


def _tilt_goalie_shares(shares: dict[str, float], height_percentile: float) -> dict[str, float]:
    tilt = (height_percentile - 50.0) / 50.0 * GOALIE_SIZE_TILT_MAX_PP
    out = dict(shares)
    out["Positional"] = max(0.0, shares["Positional"] + tilt)
    out["Athletic"] = max(0.0, shares["Athletic"] - tilt)
    return out


def _quota_counts(shares_pct: dict[str, float], total: int) -> dict[str, int]:
    raw = {label: pct / 100.0 * total for label, pct in shares_pct.items()}
    floor = {label: int(v) for label, v in raw.items()}
    remainder = total - sum(floor.values())
    by_frac = sorted(raw, key=lambda label: -(raw[label] - floor[label]))
    for label in by_frac[:remainder]:
        floor[label] += 1
    return floor


def _quota_assign(pool: list[tuple[str, np.ndarray]], label_of: dict[int, str],
                   quotas: dict[str, int]) -> dict[str, str]:
    """Globally optimal assignment against a fixed per-label quota (Hungarian
    algorithm on an expanded, square cost matrix) -- see goalie docstring
    for why this is appropriate here but not for skaters."""
    labels_expanded: list[str] = []
    for label, count in quotas.items():
        labels_expanded.extend([label] * count)
    pids = [pid for pid, _ in pool]
    n = len(pids)
    assert len(labels_expanded) == n, "quotas must sum to the pool size"
    label_to_k = {l: k for k, l in label_of.items()}
    cost = np.zeros((n, n))
    for i, (_, vec) in enumerate(pool):
        for j, label in enumerate(labels_expanded):
            cost[i, j] = -vec[label_to_k[label]]
    row_ind, col_ind = linear_sum_assignment(cost)
    return {pids[r]: labels_expanded[c] for r, c in zip(row_ind, col_ind)}


def assign_goalie_archetypes(con, goalie_player_ids: list[str]) -> dict[str, dict]:
    shares = load_archetype_shares()["G"]
    labels = list(shares.keys())
    label_of = dict(enumerate(labels))
    heights = {}
    if goalie_player_ids:
        placeholders = ", ".join("?" for _ in goalie_player_ids)
        rows = con.execute(
            f"SELECT player_id, height_in_centimeters FROM players WHERE player_id IN ({placeholders})",
            [int(pid) for pid in goalie_player_ids],
        ).fetchall()
        heights = {str(pid): h for pid, h in rows if h is not None}
    height_vals = sorted(heights.values())

    def height_pct(pid: str) -> float:
        if pid not in heights or not height_vals:
            return 50.0
        idx = bisect.bisect_left(height_vals, heights[pid])
        return idx / len(height_vals) * 100

    pool = []
    vec_by_pid: dict[str, np.ndarray] = {}
    for pid in goalie_player_ids:
        tilted = _tilt_goalie_shares(shares, height_pct(pid))
        vec = np.array([tilted[labels[k]] for k in range(len(labels))])
        vec = vec / vec.sum()
        vec_by_pid[pid] = vec
        pool.append((pid, vec))

    quotas = _quota_counts(shares, len(goalie_player_ids)) if goalie_player_ids else {}
    dominant_label = _quota_assign(pool, label_of, quotas)

    label_to_k = {l: k for k, l in label_of.items()}
    out: dict[str, dict] = {}
    for pid in goalie_player_ids:
        vec = vec_by_pid[pid] ** GOALIE_WEIGHT_SHARPNESS
        vec = vec / vec.sum()
        dom_k = label_to_k[dominant_label[pid]]
        remaining = [k for k in range(len(labels)) if k != dom_k]
        sec_k = max(remaining, key=lambda k: vec[k])
        dom_w, sec_w = float(vec[dom_k]), float(vec[sec_k])
        total = dom_w + sec_w or 1.0
        dom_w, sec_w = max(dom_w, sec_w), min(dom_w, sec_w)
        out[pid] = {
            "season": CURRENT_SEASON, "dominant": label_of[dom_k], "dominant_weight": round(dom_w / total, 4),
            "secondary": label_of[sec_k], "secondary_weight": round(sec_w / total, 4),
        }
    return out


def _hash_seed(player_id: str, salt: str) -> int:
    return int(hashlib.sha256(f"{salt}:{player_id}".encode()).hexdigest(), 16) % (2**32)


def _sample_blend(rng: random.Random, dominant: str, secondary_pool: list[str]) -> tuple[str, float, str, float]:
    secondary = rng.choice(secondary_pool)
    dominant_weight = 0.5 + 0.5 * rng.betavariate(1.8, 2.4)
    return dominant, round(dominant_weight, 4), secondary, round(1 - dominant_weight, 4)


def _choose_distinct_secondary(
        labels: list[str], probabilities: np.ndarray, dominant_index: int,
        dominant_label: str, gate) -> int:
    ranked = sorted(
        (i for i in range(len(labels)) if i != dominant_index),
        key=lambda i: (-float(probabilities[i]), i),
    )
    return next(i for i in ranked if gate(labels[i]) != dominant_label)


def fill_missing_skaters(missing: list[tuple[str, str]]) -> dict[str, dict]:
    """missing: (player_id, position) pairs with no qualifying season at all
    in the recency window -- sampled from the position's doc 02 share in
    archetype_shares.toml."""
    shares_by_pos = load_archetype_shares()
    out: dict[str, dict] = {}
    for pid, position in missing:
        pos_key = {"L": "LW", "R": "RW"}.get(position, position)
        shares = shares_by_pos[pos_key]
        labels = list(shares.keys())
        weights = [shares[l] for l in labels]
        rng = random.Random(_hash_seed(pid, "missing-skater-archetype"))
        dominant = rng.choices(labels, weights=weights, k=1)[0]
        secondary_pool = [l for l in labels if l != dominant]
        dom, dom_w, sec, sec_w = _sample_blend(rng, dominant, secondary_pool)
        out[pid] = {
            "season": CURRENT_SEASON, "dominant": dom, "dominant_weight": dom_w,
            "secondary": sec, "secondary_weight": sec_w,
        }
    return out


STAR_PLUS_TIERS = {"Star", "Elite", "Generational"}


def load_star_plus_pids() -> set[str]:
    """Star/Elite/Generational tier_proxy player_ids from the already-
    computed roster_templates.json -- used ONLY for the Star+ acceptance
    CHECK (>=6 distinct archetypes, no archetype over 30%), a report, not a
    constraint. Returns an empty set if the file doesn't exist yet."""
    path = config.PARAMS_DIR / "roster_templates_2026-27.json"
    if not path.exists():
        return set()
    data = json.loads(path.read_text(encoding="utf-8"))
    return {
        p["player_id"]
        for roster in data["teams"].values()
        for p in roster
        if p["position"] != "G" and p["quality_tier_proxy"]
        and p["quality_tier_proxy"]["tier_proxy"] in STAR_PLUS_TIERS
    }


def compute_all() -> dict:
    con = open_con([
        "moneypuck_seasonsummary_skaters", "moneypuck_shots", "events", "games",
        "player_game_stats", "rosters", "players",
    ])
    fight_rates = fighting_rate_by_player(con)
    recipes = load_archetype_recipes()
    overrides = load_archetype_overrides()

    forwards = score_group(con, build_forward_seasons, FORWARD_FEATURES, recipes["F"], "F", fight_rates, overrides)
    defense = score_group(con, build_d_seasons, D_FEATURES, recipes["D"], "D", fight_rates, overrides)

    roster_rows = con.execute(
        "SELECT player_id, position_code FROM rosters WHERE season = ?", [CURRENT_SEASON],
    ).fetchall()
    roster_positions = {str(pid): pos for pid, pos in roster_rows}

    goalie_pids = [pid for pid, pos in roster_positions.items() if pos == "G"]
    goalies_assignments = assign_goalie_archetypes(con, goalie_pids)

    classified = set(forwards["current_season_player_assignments"]) | set(defense["current_season_player_assignments"])
    missing = [
        (pid, pos) for pid, pos in roster_positions.items()
        if pos != "G" and pid not in classified
    ]
    missing_fill = fill_missing_skaters(missing)

    con.close()
    return {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "seasons_fit": SEASONS,
        "current_season_applied": CURRENT_SEASON,
        "method": "authored per-archetype recipes (archetype_recipes.toml) scored against "
                  "multi-season-blended composition features (same recency weighting as "
                  "roster_templates.py's tier proxy), z-scored within position against the "
                  "current roster; softmax + light (report-only) nudge toward doc 02 shares + "
                  f"temperature-softened top-2 blend (T={BLEND_TEMPERATURE}). No clustering. "
                  "Goalies quota-exact against archetype_shares.toml, ranked by height tilt; "
                  "missing skaters sampled the same way.",
        "enforcer_fight_rate_threshold": ENFORCER_FIGHT_RATE_THRESHOLD,
        "blend_temperature": BLEND_TEMPERATURE,
        "forwards": forwards,
        "defense": defense,
        "goalies": {
            "current_season_player_assignments": goalies_assignments,
            "n_current_season_players_classified": len(goalies_assignments),
        },
        "n_missing_skaters_filled": len(missing_fill),
        "missing_skaters_filled": missing_fill,
    }


def write_json(data: dict) -> None:
    out = config.PARAMS_DIR / "archetype_clusters.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, default=str)


def main() -> None:
    data = compute_all()
    write_json(data)
    print("archetypes: wrote params/fitted/archetype_clusters.json "
          f"({data['forwards']['n_current_season_players_classified']} forwards, "
          f"{data['defense']['n_current_season_players_classified']} D, "
          f"{data['goalies']['n_current_season_players_classified']} goalies, "
          f"{data['n_missing_skaters_filled']} missing skaters filled)")


if __name__ == "__main__":
    main()
