"""D2d item 3: 2026-27 roster templates for 01's Year 1 slot-matching -- per
real team, each roster slot's position, age, a quality-tier *proxy*, and an
archetype blend (from archetypes.py's current-season assignments).

**Cap-hit proxy: not available.** No contracts data source has been scraped
yet (11/13's open "[D] Contracts data source" item) -- this is reported as
`null` with an explicit note, not guessed.

**Quality tier proxy, not real OVR.** OVR itself is E2/D3 work (composite and
OVR weights aren't fit yet). This ranks every current-roster player by a
multi-season composite value score -- production (points/60), on-ice xG%
impact, PK TOI share, and TOI/GP (`SKATER_INDEX_WEIGHTS`, position-specific;
see `build_quality_proxies`), each blended across the player's last up to 3
seasons (50/30/20 by recency) and shrunk toward each pool's replacement
level by games played (`SKATER_SHRINKAGE_K`/`GOALIE_SHRINKAGE_K`) -- then assigns
tiers by **fixed league-wide shares** (`SKATER_TIER_SHARES`/
`GOALIE_TIER_SHARES`), not a percentile cutoff within position group. The
percentile-within-group scheme this replaced (2026-12-19 D2 review) let a
shutdown defenseman with heavy suppression/PK usage but modest offense
out-rank genuine stars just by topping the (smaller, defense-skewed) D pool
alone -- see the Lindell/Slavin/Zub/Gavrikov case in the review. Players with
no qualifying MoneyPuck row at all fall back to games_played=0, which the
shrinkage formula resolves to exactly the pool's replacement level (reported
under `n_players_data_fallback`). Still not a fitted OVR model.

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

# Tier bands as SHARES of the actual computed total, not fixed counts (doc
# 02, 2026-12-19 second review): the skater/goalie population size changes
# whenever templates are regenerated (roster churn, relocations), so a fixed
# count like "170 Depth" silently drifts from its intended proportion. Shares
# are doc 02's Year 1 numbers divided by the league totals they were quoted
# against (735 skaters, 73 goalies) -- `_assign_tiers_by_share` converts back
# to a count against whatever the real total turns out to be. `None` means
# "everyone left over" and must be the last entry. Skaters are ranked
# together across F/D, not separately per position group, because doc 02's
# calibration target describes the whole skater population, not each
# position's own pool (the old percentile-within-group scheme is why a
# shutdown D could out-rank a true star just by topping the smaller,
# defense-skewed D pool).
# Elite/Star re-split 2026-12-19 (third review): Elite moved from ~20 (0.6/team)
# to ~27 (0.85/team, 26-28), taken out of Star (50 -> 47.5, 45-50) -- doc 02
# updated to match.
SKATER_TIER_SHARES: list[tuple[str, float | None]] = [
    ("Generational", 1.5 / 735), ("Elite", 27 / 735), ("Star", 47.5 / 735), ("Top-line", 150 / 735),
    ("Middle-six", 180 / 735), ("Depth", 180 / 735), ("Fringe", 55 / 735), ("Tweener", 35 / 735),
    ("AHL and junior", None),
]
GOALIE_TIER_SHARES: list[tuple[str, float | None]] = [
    ("Elite", 4 / 73), ("Star", 7 / 73), ("Established No. 1", 11 / 73), ("Tandem / average starter", 20 / 73),
    ("Quality backup", 15 / 73), ("Backup", 10 / 73), ("Fringe NHL / AHL starter", 7 / 73),
    ("AHL and junior depth", None),
]

# Evidence floor (2026-12-19 third review): the top one or two tiers need
# enough games to trust, not just a hot small sample. Below the floor, cap at
# the tier beneath the whole gated group (not "one tier down" -- Elite itself
# requires the same floor, so a sub-floor "Generational" can't just fall to
# Elite). `tier_overrides.toml` entries are exempt -- this floor is applied
# before overrides are loaded, so an override always has the final word.
SKATER_ELITE_GP_FLOOR = 120
SKATER_ELITE_FLOOR_TIERS = {"Generational", "Elite"}
SKATER_ELITE_FLOOR_FALLBACK = "Star"
GOALIE_STAR_GP_FLOOR = 60
GOALIE_STAR_FLOOR_TIERS = {"Star", "Elite"}
GOALIE_STAR_FLOOR_FALLBACK = "Established No. 1"

# Established-player floor, goalie side (2026-12-19 fourth review): 60+ GP
# across the window can't fall below Backup.
GOALIE_ESTABLISHED_GP_FLOOR = 60
GOALIE_ESTABLISHED_FLOOR_TIERS = {"Fringe NHL / AHL starter", "AHL and junior depth"}
GOALIE_ESTABLISHED_FLOOR_FALLBACK = "Backup"

# Replacement level (2026-12-19 third review, replacing position-group mean
# as the shrinkage target): the raw value a player sitting right at the
# Depth/Fringe boundary (goalies: Backup/Fringe-NHL-AHL-starter boundary) has,
# per component -- shrinking toward THAT instead of the pool average means a
# thin-sample player regresses to "replacement level," not to "a league-
# average player," which is a materially easier bar to clear. Computed as a
# percentile-from-bottom lookup (_percentile_value) on each component's own
# distribution, at the percentile implied by doc 02's cumulative shares up to
# that boundary tier -- an approximation applied uniformly within each
# position group's own pool, not a separate accounting of each position's
# roster composition.
SKATER_REPLACEMENT_LEVEL_PERCENTILE = (
    1 - sum(share for label, share in SKATER_TIER_SHARES[:6] if share is not None)
) * 100  # through Depth
GOALIE_REPLACEMENT_LEVEL_PERCENTILE = (
    1 - sum(share for label, share in GOALIE_TIER_SHARES[:6] if share is not None)
) * 100  # through Backup

TIER_OVERRIDES_PATH = config.PARAMS_DIR.parent / "authored" / "tier_overrides.toml"

# Multi-season value: last 3 seasons a player actually has a qualifying row
# in, weighted 50/30/20 by recency (most-recent first), re-normalized when
# fewer than 3 are present. RECENCY_ORDER is the current season followed by
# the last 3 *completed* seasons newest-first -- config.SEASONS is ascending,
# so this is not simply `[CURRENT_SEASON] + SEASONS[-3:]` (that list is NOT
# recency-ordered: 2023-24 sorts before 2025-26).
RECENCY_ORDER = [CURRENT_SEASON] + list(reversed(config.SEASONS[-3:]))
RECENCY_WEIGHTS_BY_N = {1: [1.0], 2: [0.625, 0.375], 3: [0.5, 0.3, 0.2]}
# 2026-12-19 second review: 2026-27 is still partial, so its nominal recency
# weight (the 0.5 or 0.625 above, whichever slot it lands in) gets scaled down
# by how much of a season has actually happened, then every OTHER selected
# season's weight is renormalized up to fill the gap -- a 13-game current
# season shouldn't carry the same nominal weight as an 82-game prior one.
# ~35/84 is this build's estimate of how far into the season "now" is.
CURRENT_SEASON_PROGRESS_FRACTION = 35 / 84

# Doc 02's established-player floor: enough NHL games at real (not
# garbage-time) minutes means a player is a validated NHL regular and can't
# be read as a bottom-bucket scrub no matter what a thin recent sample says.
ESTABLISHED_PLAYER_GP_FLOOR = 60
ESTABLISHED_PLAYER_MIN_TOI_PER_GP = 8.0  # minutes; excludes enforcers/black-aces
_SEASON_PLACEHOLDERS = ", ".join("?" for _ in RECENCY_ORDER)

# Shrinkage toward each pool's replacement level: shrunk = (gp*raw + k*anchor)/(gp+k),
# gp = total games played across the up-to-3 seasons used. k in GP units, per
# review (2026-12-19): skaters k=25, goalies k=40 (goalie rate stats are
# noisier per game, so need a bigger anchor before trusting the raw rate).
SKATER_SHRINKAGE_K = 25
GOALIE_SHRINKAGE_K = 40

# Every (playerId, season, situation) row in the recency window, relaxed to
# games_played >= 1 (the old single-season ">= 3 GP" admission bar is gone --
# multi-season blending + shrinkage now do that job jointly, across however
# many thin seasons a player has). Pivoted to one row per (player, season) in
# Python; situations needed: 'all' (points, games_played, total icetime),
# '5on5' (on-ice xG% at 5v5, to dodge special-teams distortion), '4on5' (PK
# icetime, for pk_share).
SKATER_ROWS_SQL = f"""
    SELECT playerId, season, position, team, games_played, situation, icetime,
        I_F_points, onIce_xGoalsPercentage
    FROM moneypuck_seasonsummary_skaters
    WHERE situation IN ('all', '5on5', '4on5') AND season IN ({_SEASON_PLACEHOLDERS}) AND position != 'G'
"""
GOALIE_ROWS_SQL = f"""
    SELECT playerId, season, games_played, icetime, xGoals, goals
    FROM moneypuck_seasonsummary_goalies
    WHERE situation = 'all' AND season IN ({_SEASON_PLACEHOLDERS})
"""


def _percentile_value(values: list[float], pct: float) -> float:
    """Inverse of _percentile_rank: the value sitting at percentile `pct`
    (0-100, 0=worst/bottom) in `values`, via linear interpolation between the
    two nearest ranks. Used to find the "replacement level" raw value at a
    tier boundary, not just the pool mean."""
    if not values:
        return 0.0
    ordered = sorted(values)
    n = len(ordered)
    if n == 1:
        return ordered[0]
    pos = pct / 100 * (n - 1)
    lo = int(pos)
    hi = min(lo + 1, n - 1)
    frac = pos - lo
    return ordered[lo] + frac * (ordered[hi] - ordered[lo])


VALID_OVERRIDE_RANKS = {"top", "middle", "bottom"}


def load_tier_overrides(path=None) -> dict[str, dict]:
    """{player_id: {"tier": str, "rank_in_tier": int | None, "rank": str,
    "note": str}} from tier_overrides.toml -- matched strictly by player_id
    (never name), per the D2 review: real rosters already have multiple
    same-surname players (two Petterssons, two Hugheses), so a name match
    risks silently overriding the wrong one. Missing file -> no overrides,
    not an error (keeps this usable before the file exists).

    Two ways to position a player within its forced tier (2026-12-19 fourth
    review adds the second):
    - `rank_in_tier` (int, legacy): an EXACT slot -- 1 is the tier's best.
      Only the original three Elite overrides use this.
    - `rank` (str: "top"/"middle"/"bottom", default "middle" when a tier
      override has neither field): a REGION, not an exact slot -- "top"
      pulls a player ahead of every non-exact-slotted, non-top tiermate
      regardless of its own computed value; "bottom" pushes it behind every
      other tiermate the same way; "middle" (the default) means "no
      positional constraint" -- it ranks by its own computed value exactly
      like a player with no override at all. This is why the three
      Generational overrides (no `rank_in_tier`, no `rank`) are unaffected
      by this feature: defaulting to "middle" for them is a no-op, since
      with nothing else claiming "top" or "bottom" in that tier, "middle"
      covers the whole tier and value-ranks them exactly as before."""
    import tomllib

    file_path = path or TIER_OVERRIDES_PATH
    if not file_path.exists():
        return {}
    with open(file_path, "rb") as f:
        doc = tomllib.load(f)
    overrides: dict[str, dict] = {}
    for entry in doc.get("override", []):
        pid = str(entry["player_id"])
        rank = entry.get("rank", "middle")
        if rank not in VALID_OVERRIDE_RANKS:
            raise ValueError(f"tier_overrides.toml: player_id {pid} has invalid rank {rank!r}")
        overrides[pid] = {
            "tier": entry["tier"], "rank_in_tier": entry.get("rank_in_tier"), "rank": rank,
            "note": entry.get("note", ""),
        }
    return overrides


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


def _assign_tiers_by_share(
    scored: list[tuple[str, float]], bands: list[tuple[str, "float | None"]]
) -> dict[str, str]:
    """Rank `scored` (playerId, value) descending and hand out tier labels by
    `bands`' shares of len(scored), rounded to a count at this specific
    population size (doc 02, 2026-12-19: shares, not fixed counts, since the
    population size drifts across regenerations). The last band's share must
    be None ("whoever's left"); every earlier band gets round(share * total)
    players, in order -- ties break by the existing sort order (stable
    sort), which is fine since this is a deterministic rebuild, not a live
    ranking."""
    order = sorted(scored, key=lambda t: -t[1])
    total = len(order)
    assignment: dict[str, str] = {}
    idx = 0
    for label, share in bands:
        count = None if share is None else round(share * total)
        take = order[idx:] if count is None else order[idx: idx + count]
        for pid, _ in take:
            assignment[pid] = label
        idx += len(take)
    return assignment


def _shrink(raw: float, gp: int, anchor: float, k: int) -> float:
    """Empirical-Bayes-style shrinkage toward `anchor`: a thin-sample player
    (low gp) ends up close to `anchor`; a full-sample player ends up close to
    `raw`. k is in games-played units -- at gp == k, the shrunk value is
    exactly the midpoint of raw and anchor. `anchor` is the pool's
    replacement-level value (see SKATER_REPLACEMENT_LEVEL_PERCENTILE), not
    its mean, per the 2026-12-19 third review -- callers pass that in."""
    return (gp * raw + k * anchor) / (gp + k) if (gp + k) else anchor


LOW_TIERS_SKATER = {"Fringe", "Tweener", "AHL and junior"}
# "Top-line" is 02's tier whose stated typical role is "Top-6 forward / top-4
# D" -- the validation bar the D2d review asked for ("top-4 D tiers").
TOP4_OR_BETTER_TIERS = {"Top-line", "Star", "Elite", "Generational"}
LOW_TIERS_GOALIE = {"Backup", "Fringe NHL / AHL starter", "AHL and junior depth"}
HIGH_WORKLOAD_GP_FRACTION_SKATER = 55 / 84  # ~2/3 of a full season
HIGH_WORKLOAD_GP_FRACTION_GOALIE = 30 / 82

# Composite quality-index weights (D2 rebalance, 2026-12-19 review). The prior
# weights put a combined 55-65% on suppression + PK share for defensemen,
# which is why Lindell, Slavin, Zub and Gavrikov -- all real shutdown D with
# modest points -- came out "Elite": defensive role trust alone could carry a
# player there with no production or two-way impact required. `onice_xg_impact`
# (on-ice xG% -- for vs. against, mostly at 5v5) now does the job the old
# separate `corsi` + `suppression` axes did, as ONE signal that already nets
# offense against defense instead of rewarding shutdown usage twice over
# (suppression axis + PK-share axis both skewed defensive). `toi_per_gp`
# (total minutes per game, all situations) replaces "absolute 5v5 icetime" as
# the usage/trust signal -- more direct, and not 5v5-only. Majority of the
# weight is now production + on-ice xG impact for both positions (65% F / 60%
# D), with usage and PK share making up the rest -- a player needs to actually
# produce or swing on-ice xG, not just log competent defensive minutes, to
# reach the top tiers.
SKATER_INDEX_WEIGHTS = {
    "F": {"production": 0.40, "onice_xg_impact": 0.25, "toi_per_gp": 0.25, "pk_share": 0.10},
    "D": {"production": 0.20, "onice_xg_impact": 0.40, "toi_per_gp": 0.25, "pk_share": 0.15},
}


def _pivot_skater_rows(rows: list[tuple]) -> dict[str, dict[str, dict]]:
    """rows: (playerId, season, position, team, games_played, situation,
    icetime, points, onice_xgoals_pct). Returns pid -> {season -> per-season
    dict}, so the caller can pick whichever up-to-3 seasons it wants per
    player and blend them -- unlike the old single-season pivot, a player can
    (and for thin-sample players, should) contribute more than one season."""
    by_player: dict[str, dict[str, dict]] = {}
    for pid, season, position, team, gp, situation, icetime, points, xgpct in rows:
        seasons = by_player.setdefault(str(pid), {})
        srec = seasons.setdefault(season, {
            "position": position, "team": team, "games_played": gp,
            "icetime_all": 0.0, "points_all": 0.0, "pk_icetime": 0.0,
            "xg_impact_5v5": None, "xg_impact_all": None,
        })
        if situation == "all":
            srec["icetime_all"] = icetime or 0.0
            srec["points_all"] = points or 0.0
            srec["xg_impact_all"] = xgpct
        elif situation == "5on5":
            srec["xg_impact_5v5"] = xgpct
        elif situation == "4on5":
            srec["pk_icetime"] = icetime or 0.0
    return by_player


def _select_recency_seasons(available: dict[str, dict]) -> list[str]:
    """Up to 3 seasons present in `available`, ordered newest-first per
    RECENCY_ORDER (not whatever order the dict happens to iterate in)."""
    return [s for s in RECENCY_ORDER if s in available][:3]


def _recency_weights(chosen: list[str]) -> list[float]:
    """Nominal 50/30/20-by-recency weights for `chosen`, with the current
    season's slice scaled by CURRENT_SEASON_PROGRESS_FRACTION (it's a partial
    season, so its nominal weight overstates how much data it actually is)
    and every other season renormalized up to cover the gap, so the weights
    still sum to 1. A no-current-season chosen list is untouched."""
    weights = list(RECENCY_WEIGHTS_BY_N[len(chosen)])
    if chosen[0] != CURRENT_SEASON:
        return weights
    weights[0] *= CURRENT_SEASON_PROGRESS_FRACTION
    total = sum(weights)
    return [w / total for w in weights]


def _blend_skater_raw(seasons_data: dict[str, dict]) -> dict[str, float | int | str | None]:
    """Blends a player's up-to-3 most-recent seasons (50/30/20 by recency,
    re-normalized for fewer) into one set of raw rate components. A player
    with zero qualifying seasons gets all-zero raw components and
    games_played=0 -- `_shrink` then pulls them to exactly the position-group
    mean, which is the intended "no MoneyPuck data" fallback (see module
    docstring and the D2 review's 9-null list)."""
    chosen = _select_recency_seasons(seasons_data)
    if not chosen:
        return {
            "production": 0.0, "onice_xg_impact": 0.0, "toi_per_gp": 0.0, "pk_share": 0.0,
            "games_played": 0, "production_season": None, "position": None, "team": None,
        }
    weights = _recency_weights(chosen)
    production = onice_xg_impact = toi_per_gp = pk_share = 0.0
    total_gp = 0
    for season, w in zip(chosen, weights):
        s = seasons_data[season]
        gp = s["games_played"]
        total_gp += gp
        production += w * (s["points_all"] / s["icetime_all"] * 3600 if s["icetime_all"] else 0.0)
        xg_impact = s["xg_impact_5v5"] if s["xg_impact_5v5"] is not None else (s["xg_impact_all"] or 0.0)
        onice_xg_impact += w * xg_impact
        toi_per_gp += w * (s["icetime_all"] / gp / 60 if gp else 0.0)
        pk_share += w * (s["pk_icetime"] / s["icetime_all"] if s["icetime_all"] else 0.0)
    latest = seasons_data[chosen[0]]
    return {
        "production": production, "onice_xg_impact": onice_xg_impact, "toi_per_gp": toi_per_gp,
        "pk_share": pk_share, "games_played": total_gp, "production_season": chosen[0],
        "position": latest["position"], "team": latest["team"],
    }


def _pivot_goalie_rows(rows: list[tuple]) -> dict[str, dict[str, dict]]:
    by_player: dict[str, dict[str, dict]] = {}
    for pid, season, gp, icetime, xgoals, goals in rows:
        by_player.setdefault(str(pid), {})[season] = {
            "games_played": gp, "icetime": icetime or 0.0, "xGoals": xgoals or 0.0, "goals": goals or 0.0,
        }
    return by_player


def _blend_goalie_raw(seasons_data: dict[str, dict]) -> dict[str, float | int | str | None]:
    chosen = _select_recency_seasons(seasons_data)
    if not chosen:
        return {"gsax60": 0.0, "games_played": 0, "production_season": None}
    weights = _recency_weights(chosen)
    gsax60 = 0.0
    total_gp = 0
    for season, w in zip(chosen, weights):
        s = seasons_data[season]
        total_gp += s["games_played"]
        gsax60 += w * ((s["xGoals"] - s["goals"]) / s["icetime"] * 3600 if s["icetime"] else 0.0)
    return {"gsax60": gsax60, "games_played": total_gp, "production_season": chosen[0]}


def build_quality_proxies(con, roster_positions: dict[str, str]) -> dict[str, dict]:
    """Returns {player_id: {"value", "tier_proxy", "production_season",
    "games_played", "likely_undervalued_role_player", "data_fallback"}} for
    every player in `roster_positions` (player_id -> this season's roster
    position code, including "G" -- the current season's rostered players.
    Tiers are assigned by fixed league-wide counts among exactly this
    population, per the D2 review, not the broader multi-season pool used
    below to estimate stable position-group means for shrinkage).

    `roster_positions` (not just a set of ids) matters for the ~9 players
    with zero qualifying MoneyPuck rows at all (see module docstring): they
    have no position from the stats table, so their *roster* position is the
    only way to bucket them into F vs. D for shrinkage/ranking.

    Per-player, per-position-group raw components (SKATER_INDEX_WEIGHTS):
    production (points/60), on-ice xG% impact (mostly at 5v5, one signal that
    already nets offense created against offense allowed -- replaces the old
    separate corsi + suppression axes, see SKATER_INDEX_WEIGHTS comment), PK
    TOI share, and TOI/GP (usage/trust). Each is blended across up to 3 of
    the player's most recent seasons (50/30/20 by recency), then shrunk
    toward the pool's replacement level by games played (SKATER_SHRINKAGE_K),
    then converted to a 0-100 percentile before weighting -- percentiles stay
    bounded so no single axis can dominate the way an unbounded z-score could
    (see d2d-roster-templates.md's original Tanev investigation for why that
    matters). Goalies are the GSAx/60 equivalent (GOALIE_SHRINKAGE_K).

    Tiers are assigned by `_assign_tiers_by_share` over this population only --
    not a percentile cutoff -- so the Generational/Elite/etc. counts track
    the fixed league-wide shares, independent of how the broader pool
    scores."""
    roster_pids = set(roster_positions)
    skater_pids = {pid for pid, pos in roster_positions.items() if pos != "G"}
    goalie_pids = {pid for pid, pos in roster_positions.items() if pos == "G"}

    skater_rows = con.execute(SKATER_ROWS_SQL, RECENCY_ORDER).fetchall()
    skater_seasons_by_player = _pivot_skater_rows(skater_rows)
    for pid in skater_pids:
        skater_seasons_by_player.setdefault(pid, {})
    blended = {pid: _blend_skater_raw(seasons) for pid, seasons in skater_seasons_by_player.items()}

    def _position_group(pid: str) -> str:
        """Real position from the stats table when available (a player can
        have logged games at a non-roster-listed position); falls back to
        the roster's own position code for the zero-data players, who have
        no stats-table position at all."""
        pos = blended[pid]["position"] or roster_positions.get(pid)
        return "D" if pos == "D" else "F"

    out: dict[str, dict] = {}
    for pos_group_label in ("F", "D"):
        pool_pids = [pid for pid in blended if _position_group(pid) == pos_group_label]
        if not pool_pids:
            continue
        components = ("production", "onice_xg_impact", "toi_per_gp", "pk_share")
        replacement = {
            c: _percentile_value([blended[pid][c] for pid in pool_pids], SKATER_REPLACEMENT_LEVEL_PERCENTILE)
            for c in components
        }

        roster_pool_pids = [pid for pid in pool_pids if pid in skater_pids]
        shrunk = {
            pid: {c: _shrink(blended[pid][c], blended[pid]["games_played"], replacement[c], SKATER_SHRINKAGE_K)
                  for c in components}
            for pid in roster_pool_pids
        }
        weights = SKATER_INDEX_WEIGHTS[pos_group_label]
        comp_pct = {c: _percentile_rank([shrunk[pid][c] for pid in roster_pool_pids]) for c in components}
        value = [sum(weights[c] * comp_pct[c][i] for c in components) for i in range(len(roster_pool_pids))]

        gp_fraction = HIGH_WORKLOAD_GP_FRACTION_SKATER
        for pid, v in zip(roster_pool_pids, value):
            b = blended[pid]
            out[pid] = {
                "value": v, "production_season": b["production_season"], "games_played": b["games_played"],
                "data_fallback": b["games_played"] == 0,
                "_high_workload": b["games_played"] >= gp_fraction * 82,
                "_toi_per_gp": b["toi_per_gp"],
            }

    tiered = _assign_tiers_by_share(
        [(pid, out[pid]["value"]) for pid in out], SKATER_TIER_SHARES,
    )
    for pid, tier in tiered.items():
        out[pid]["tier_proxy"] = tier
        out[pid]["likely_undervalued_role_player"] = tier in LOW_TIERS_SKATER and out[pid].pop("_high_workload")
    for pid in out:
        out[pid].pop("_high_workload", None)

    # Doc 02's established-player floor: a validated NHL regular (enough
    # games, at real minutes -- not a black-ace who dressed but never played)
    # can't be read as bottom-bucket, whatever a thin recent sample says. Only
    # ever bumps UP (Tweener/AHL and junior -> Fringe), never down, so it can
    # push the realized tier counts slightly off their nominal share targets
    # -- expected, and the whole point of a floor override.
    for pid, v in out.items():
        if (v.get("_toi_per_gp", 0) >= ESTABLISHED_PLAYER_MIN_TOI_PER_GP
                and v["games_played"] >= ESTABLISHED_PLAYER_GP_FLOOR
                and v.get("tier_proxy") in ("Tweener", "AHL and junior")):
            v["tier_proxy"] = "Fringe"
    for v in out.values():
        v.pop("_toi_per_gp", None)

    # Evidence floor (2026-12-19 third review): Elite/Generational need 120+
    # games across the window, full stop -- a hot small sample can't claim
    # either tier on its own. Falls all the way to Star (not "one tier
    # down"), since Elite itself carries the same floor.
    for v in out.values():
        if v["tier_proxy"] in SKATER_ELITE_FLOOR_TIERS and v["games_played"] < SKATER_ELITE_GP_FLOOR:
            v["tier_proxy"] = SKATER_ELITE_FLOOR_FALLBACK

    goalie_rows = con.execute(GOALIE_ROWS_SQL, RECENCY_ORDER).fetchall()
    goalie_seasons_by_player = _pivot_goalie_rows(goalie_rows)
    for pid in goalie_pids:
        goalie_seasons_by_player.setdefault(pid, {})
    goalie_blended = {
        pid: _blend_goalie_raw(seasons) for pid, seasons in goalie_seasons_by_player.items() if pid in goalie_pids
    }
    if goalie_blended:
        goalie_replacement = _percentile_value(
            [b["gsax60"] for b in goalie_blended.values()], GOALIE_REPLACEMENT_LEVEL_PERCENTILE,
        )
        roster_goalie_pids = list(goalie_blended.keys())
        shrunk_gsax = {
            pid: _shrink(
                goalie_blended[pid]["gsax60"], goalie_blended[pid]["games_played"], goalie_replacement,
                GOALIE_SHRINKAGE_K)
            for pid in roster_goalie_pids
        }
        pct = _percentile_rank([shrunk_gsax[pid] for pid in roster_goalie_pids])
        for pid, v in zip(roster_goalie_pids, pct):
            b = goalie_blended[pid]
            out[pid] = {
                "value": v, "production_season": b["production_season"], "games_played": b["games_played"],
                "data_fallback": b["games_played"] == 0,
                "_high_workload": b["games_played"] >= HIGH_WORKLOAD_GP_FRACTION_GOALIE * 82,
            }
        goalie_tiered = _assign_tiers_by_share(
            [(pid, out[pid]["value"]) for pid in roster_goalie_pids], GOALIE_TIER_SHARES,
        )
        for pid, tier in goalie_tiered.items():
            out[pid]["tier_proxy"] = tier
            out[pid]["likely_undervalued_role_player"] = tier in LOW_TIERS_GOALIE and out[pid].pop("_high_workload")
        for pid in roster_goalie_pids:
            out[pid].pop("_high_workload", None)

        # Evidence floor, goalie side: Star/Elite need 60+ games across the
        # window; below that, fall to Established No. 1 (not "one tier
        # down" -- Star itself carries the same floor).
        for pid in roster_goalie_pids:
            v = out[pid]
            if v["tier_proxy"] in GOALIE_STAR_FLOOR_TIERS and v["games_played"] < GOALIE_STAR_GP_FLOOR:
                v["tier_proxy"] = GOALIE_STAR_FLOOR_FALLBACK

        # Established-player floor, goalie side (2026-12-19 fourth review):
        # 60+ games across the window is a validated NHL regular -- can't
        # read as bottom-bucket no matter how a thin recent stretch scores.
        # Mirrors the skater established floor (ESTABLISHED_PLAYER_GP_FLOOR),
        # just without a TOI qualifier -- a goalie's icetime per game is
        # already close to uniform (a start is a start), so there's no
        # equivalent "played a lot but at garbage-time minutes" case to guard
        # against the way there is for a skater.
        for pid in roster_goalie_pids:
            v = out[pid]
            if v["tier_proxy"] in GOALIE_ESTABLISHED_FLOOR_TIERS and v["games_played"] >= GOALIE_ESTABLISHED_GP_FLOOR:
                v["tier_proxy"] = GOALIE_ESTABLISHED_FLOOR_FALLBACK

    # Hand-picked overrides (tier_overrides.toml): applied last, after every
    # computed rule (shares, established floor, evidence floor) -- an
    # override is a deliberate human call that supersedes all of them, not
    # just another input to blend in. Matched strictly by player_id.
    overrides = load_tier_overrides()
    for pid, ov in overrides.items():
        if pid in out:
            out[pid]["tier_proxy"] = ov["tier"]
            out[pid]["_forced_rank_in_tier"] = ov["rank_in_tier"]
            out[pid]["_forced_region"] = ov["rank"]  # "top" / "middle" / "bottom"
            out[pid]["_override_note"] = ov["note"]

    # Rank within tier (100 = best in the tier, 0 = worst), per the engine's
    # rank-based slot-jitter interpolation (SlotMatcher) -- computed AFTER
    # every tier-membership rule above (established floor, evidence floor,
    # overrides), so a moved player ranks among its FINAL tier's real
    # population, not its old one.
    #
    # Two independent ways an override can affect position (see
    # load_tier_overrides): an exact `rank_in_tier` claims that literal slot
    # (1 = top); a `rank` REGION ("top"/"middle"/"bottom") instead pulls a
    # player to the front/back of the tier relative to everyone else, but
    # still ranked by value *within* its region if more than one player
    # shares it. "middle" (the default when an override has neither field)
    # is not a region at all -- it just means "no constraint," so it's
    # folded into the same pool as players with no override.
    #
    # Keyed by (is_goalie, tier_proxy), not just tier_proxy -- skaters and
    # goalies both have an "Elite" label but are two completely separate
    # tier systems (different shares, different populations); grouping them
    # under the same string would merge a 27-skater Elite pool with a
    # 4-goalie Elite pool into one bogus combined ranking.
    by_tier: dict[tuple[bool, str], list[str]] = {}
    for pid, v in out.items():
        by_tier.setdefault((pid in goalie_pids, v["tier_proxy"]), []).append(pid)
    for tier, pids in by_tier.items():
        n = len(pids)
        slots: list[str | None] = [None] * n
        exact = [
            (out[pid]["_forced_rank_in_tier"], pid) for pid in pids
            if out[pid].get("_forced_rank_in_tier") is not None
        ]
        for rank, pid in exact:
            slots[rank - 1] = pid
        exact_pids = {pid for _, pid in exact}
        top_region = [pid for pid in pids if pid not in exact_pids and out[pid].get("_forced_region") == "top"]
        bottom_region = [pid for pid in pids if pid not in exact_pids and out[pid].get("_forced_region") == "bottom"]
        unconstrained = [
            pid for pid in pids
            if pid not in exact_pids and pid not in top_region and pid not in bottom_region
        ]
        fill_order = (
            sorted(top_region, key=lambda p: -out[p]["value"])
            + sorted(unconstrained, key=lambda p: -out[p]["value"])
            + sorted(bottom_region, key=lambda p: -out[p]["value"])
        )
        it = iter(fill_order)
        ranked = [slot if slot is not None else next(it) for slot in slots]
        for i, pid in enumerate(ranked):
            out[pid]["tier_rank"] = i + 1
            out[pid]["tier_rank_percentile"] = round((n - 1 - i) / (n - 1) * 100, 2) if n > 1 else 100.0
            out[pid]["tier_size"] = n

    for pid, v in out.items():
        v["percentile"] = round(v.pop("value"), 2)
        v["override_note"] = v.pop("_override_note", None)
        v.pop("_forced_rank_in_tier", None)
        v.pop("_forced_region", None)
    return out


# Display-only D labels (doc 02, 2026-12-19 third review): one skater tier
# enum/scale, but a defenceman's Top-line/Middle-six/Depth tier shows under
# its D-specific role name. Never compare/store/match on these -- they're a
# presentation layer over `tier_proxy`, which keeps its real name everywhere
# else (JSON, tier counts, shares).
D_TIER_DISPLAY_LABELS = {"Top-line": "Top-four", "Middle-six": "Second pair", "Depth": "Third pair"}


def display_tier_label(tier_proxy: str, position: str) -> str:
    return D_TIER_DISPLAY_LABELS.get(tier_proxy, tier_proxy) if position == "D" else tier_proxy


def write_csv_report(data: dict, path) -> None:
    """Every rostered slot, one row each: name, team, position, tier
    (D-display-label aware), rank within tier, value, games played, archetype
    blend (dominant/secondary archetype + weight, blank when the player has
    no blend -- see archetypes.py's current-season classification floor),
    and whether an override applied. Local inspection output -- never
    written into params/ or docs/, and the caller is responsible for keeping
    it out of git (see module docstring: this is a D2 review artifact, not a
    build output)."""
    import csv

    with open(path, "w", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        writer.writerow([
            "name", "team", "position", "tier", "tier_rank", "tier_size", "value", "games_played",
            "dominant_archetype", "dominant_weight", "secondary_archetype", "secondary_weight",
            "override_applied", "override_note",
        ])
        for team, roster in sorted(data["teams"].items()):
            for p in roster:
                a = p["archetype_blend"]
                archetype_cols = (
                    [a["dominant"], a["dominant_weight"], a["secondary"], a["secondary_weight"]]
                    if a else ["", "", "", ""]
                )
                q = p["quality_tier_proxy"]
                if q is None:
                    writer.writerow(
                        [p["name"], team, p["position"], "n/a", "", "", "", ""] + archetype_cols + ["no", ""]
                    )
                    continue
                overridden = bool(q.get("override_note"))
                writer.writerow(
                    [
                        p["name"], team, p["position"], display_tier_label(q["tier_proxy"], p["position"]),
                        q["tier_rank"], q["tier_size"], q["percentile"], q["games_played"],
                    ]
                    + archetype_cols
                    + ["yes" if overridden else "no", q.get("override_note") or ""]
                )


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
    lookup.update(data.get("missing_skaters_filled", {}))
    return lookup


def compute_all() -> dict:
    con = open_con(["rosters", "players", "moneypuck_seasonsummary_skaters", "moneypuck_seasonsummary_goalies"])

    roster_rows = con.execute(
        "SELECT team, player_id, position_code, first_name, last_name FROM rosters WHERE season = ?",
        [CURRENT_SEASON],
    ).fetchall()
    roster_positions = {str(player_id): position_code for _, player_id, position_code, _, _ in roster_rows}

    quality = build_quality_proxies(con, roster_positions)
    archetypes = build_archetype_lookup()

    bio_rows = con.execute("SELECT player_id, birth_date FROM players").fetchall()
    birth_by_id = {str(pid): bd for pid, bd in bio_rows}

    teams: dict[str, list[dict]] = {}
    n_no_quality, n_no_archetype, n_data_fallback = 0, 0, 0
    for team, player_id, position_code, first, last in roster_rows:
        pid = str(player_id)
        q = quality.get(pid)
        a = archetypes.get(pid)
        if q is None:
            n_no_quality += 1
        elif q["data_fallback"]:
            n_data_fallback += 1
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
            "position": found["position"],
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
        "quality_tier_proxy_note": "rank by a multi-season (50/30/20 recency-weighted, last up to 3 seasons) "
                                    "composite value score -- production (points/60), on-ice xG% impact "
                                    "(mostly 5v5), PK TOI share, and TOI/GP (SKATER_INDEX_WEIGHTS, "
                                    "position-specific), shrunk toward the position mean below "
                                    "~SKATER_SHRINKAGE_K games; GSAx/60 equivalent for goalies "
                                    "(~GOALIE_SHRINKAGE_K). Tier is assigned by FIXED LEAGUE-WIDE COUNTS "
                                    "(SKATER_TIER_SHARES/GOALIE_TIER_SHARES), not a percentile cutoff. NOT a "
                                    "fitted OVR",
        "n_teams": len(teams),
        "n_players_total": sum(len(v) for v in teams.values()),
        "n_players_missing_quality_proxy": n_no_quality,
        "n_players_data_fallback": n_data_fallback,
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
        f"Missing a quality-tier proxy entirely (shouldn't happen -- every roster player gets one, even a "
        f"zero-data fallback): {data['n_players_missing_quality_proxy']}/{data['n_players_total']}.",
        f"Zero qualifying MoneyPuck rows in the recency window (shrunk fully to replacement level -- "
        f"see the list below): {data['n_players_data_fallback']}/{data['n_players_total']}.",
        f"Missing an archetype blend (too few 2026-27 games to classify, see archetypes.py's current-season "
        f"floor): {data['n_players_missing_archetype_blend']}/{data['n_players_total']}.",
        "",
        "## Players with no MoneyPuck data (quality proxy fell back to replacement level)",
        "",
        "| Team | Player | Pos | Tier proxy | Games played (any season, outside the recency window) |",
        "|---|---|---|---|---|",
    ]
    for team, roster in sorted(data["teams"].items()):
        for p in roster:
            q = p["quality_tier_proxy"]
            if q and q["data_fallback"]:
                tier_label = display_tier_label(q["tier_proxy"], p["position"])
                lines.append(f"| {team} | {p['name']} | {p['position']} | {tier_label} | 0 in-window |")
    lines += [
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
        tier_label = display_tier_label(v["tier_proxy"], v["position"])
        lines.append(
            f"| {v['name']} | {tier_label} | {v['percentile']:.0f} pct | "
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
    for label, _share in SKATER_TIER_SHARES:
        if label in skater_tier_counts:
            lines.append(f"| {label} | {skater_tier_counts[label]} |")
    lines += ["", "## Quality-tier-proxy distribution (league-wide, goalies)", "", "| Tier proxy | Count |", "|---|---|"]
    for label, _share in GOALIE_TIER_SHARES:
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
        f"**{len(flagged)} players** sit in a bottom quality-tier bucket despite a blended games-played total "
        f"(across up to 3 recency-weighted seasons) at or above the high-workload bar -- worth a second look,",
        "not a strong claim, since tiers are now fixed-count bands rather than a percentile cutoff. Marked "
        "`likely_undervalued_role_player: true` in the JSON.",
        "",
        "| Team | Player | Pos | Tier proxy | Games played |",
        "|---|---|---|---|---|",
    ]
    for team, p in flagged[:25]:
        q = p["quality_tier_proxy"]
        tier_label = display_tier_label(q["tier_proxy"], p["position"])
        lines.append(f"| {team} | {p['name']} | {p['position']} | {tier_label} | {q['games_played']} |")
    if len(flagged) > 25:
        lines.append(f"| ... | ({len(flagged) - 25} more in the JSON) | | | |")

    lines += ["", "## Example team in full (sanity check) -- TOR", ""]
    tor = data["teams"].get("TOR", [])
    lines += ["| Player | Pos | Age | Tier proxy (percentile) | Archetype (dominant / secondary) |", "|---|---|---|---|---|"]
    for p in tor:
        q = p["quality_tier_proxy"]
        a = p["archetype_blend"]
        flag = " *(flagged -- see above)*" if q and q["likely_undervalued_role_player"] else ""
        tier_label = display_tier_label(q["tier_proxy"], p["position"]) if q else None
        q_s = f"{tier_label} ({q['percentile']:.0f} pct, {q['production_season']}){flag}" if q else "n/a (no production row)"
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
        "- **TOI/GP is total minutes per game, all situations** -- a proxy for coach trust/usage, not a",
        "  real line/pair rank; moneypuck's season-summary file has no shift-level line assignment (that",
        "  lives in `reality`'s `shifts` table, used by D2c's base-rates fit, not joined in here).",
        "- **Tiers are fixed league-wide shares (SKATER_TIER_SHARES/GOALIE_TIER_SHARES), ranked across the",
        "  current roster population only** -- the broader multi-season pool queried from MoneyPuck (anyone",
        "  with a qualifying row, including players no longer rostered) is used only to estimate stable",
        "  position-group replacement levels for shrinkage, never for the tier cutoff itself.",
        "- **Each player's value blends up to 3 of his most recent seasons** (50/30/20 by recency,",
        "  re-normalized for fewer), which assumes on-ice rates are reasonably stable across the blended",
        "  window rather than correcting for any league-wide era shift between them.",
        "- Full per-team, per-player detail (all 32 teams) is in the JSON; this report only prints one",
        "  team in full plus league-wide summaries.",
    ]
    out = config.REPORTS_DIR / "d2d-roster-templates.md"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("\n".join(lines) + "\n", encoding="utf-8")


TIER_REPORT_CSV_PATH = config.REPO_ROOT / "data" / "reports" / "tier_report_2026-27.csv"


def main() -> None:
    data = compute_all()
    write_json(data)
    write_report(data)
    TIER_REPORT_CSV_PATH.parent.mkdir(parents=True, exist_ok=True)
    write_csv_report(data, TIER_REPORT_CSV_PATH)
    print(f"roster_templates: {data['n_teams']} teams, {data['n_players_total']} players, wrote "
          "params/fitted/roster_templates_2026-27.json, docs/reports/d2d-roster-templates.md, and "
          f"{TIER_REPORT_CSV_PATH} (gitignored -- local inspection only, not a build output).")


if __name__ == "__main__":
    main()
