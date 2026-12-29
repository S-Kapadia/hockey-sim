"""D2c: base rates, fit from the Reality DB's clean tables (tooling/reality) --
03b-sim-math.md's data-requirements table, computed per 11-data-and-calibration.md's
calibration philosophy (every parameter is a central value plus a range, the spread
across the 7 completed seasons 2019-20 to 2025-26, not a bare number).

Reads data/clean/*.parquet directly (not reality.duckdb's views, which bake in a
relative path from wherever `reality build` last ran). Regular season only
(game_type=2); playoffs and the 2026-27 current season are out of scope here.

Run: python -m fits.base_rates
Writes params/fitted/base_rates.json and docs/reports/d2c-base-rates.md.
"""
from __future__ import annotations

import json
from collections import defaultdict
from datetime import datetime, timezone
from time import perf_counter

import duckdb

from . import config

SEASONS = config.SEASONS
SEASONS_SQL = "(" + ",".join(f"'{s}'" for s in SEASONS) + ")"
HOME_ICE_SQL = "(" + ",".join(f"'{s}'" for s in config.HOME_ICE_SEASONS) + ")"

STATE_CASE = """
    CASE WHEN opp_goalie_in = 0 THEN 'empty_net'
         WHEN own_skaters = 5 AND opp_skaters = 5 THEN '5v5'
         WHEN own_skaters = 5 AND opp_skaters = 4 THEN '5v4'
         WHEN own_skaters = 4 AND opp_skaters = 5 THEN '4v5'
         WHEN own_skaters = 4 AND opp_skaters = 4 THEN '4v4'
         WHEN own_skaters = 3 AND opp_skaters = 3 THEN '3v3'
         WHEN own_skaters = 5 AND opp_skaters = 3 THEN '5v3'
         ELSE 'other' END
"""
SCORE_CASE = """
    CASE WHEN own_score > opp_score THEN 'leading'
         WHEN own_score < opp_score THEN 'trailing'
         ELSE 'tied' END
"""
# coarse 5v5 / PP / PK split for deployment shares (03b section 1) -- excludes
# empty-net and 3-skater states, which aren't "special teams" in the usual sense.
STATE_GROUP_CASE = """
    CASE WHEN own_goalie_in = 0 OR opp_goalie_in = 0 THEN 'other'
         WHEN own_skaters = 5 AND opp_skaters = 5 THEN '5v5'
         WHEN own_skaters > opp_skaters AND own_skaters >= 4 THEN 'PP'
         WHEN own_skaters < opp_skaters AND opp_skaters >= 4 THEN 'PK'
         ELSE 'other' END
"""


# ---------------------------------------------------------------------------
# DB setup
# ---------------------------------------------------------------------------

def _glob(table: str) -> str:
    return (config.DEFAULT_CLEAN_ROOT / table / "*" / "data.parquet").as_posix()


def create_regular_season_games(con: duckdb.DuckDBPyConnection) -> None:
    """Materialize the shared regular-season game key once (NHL game type 2)."""
    con.execute("""
        CREATE OR REPLACE TEMP TABLE regular_season_games AS
        SELECT game_id, season FROM games WHERE game_type = 2
    """)


def create_regular_season_view(con: duckdb.DuckDBPyConnection, view_name: str, source_name: str) -> None:
    """Expose game-backed data for regular-season games only (NHL game type 2)."""
    if not view_name.replace("_", "").isalnum() or not source_name.replace("_", "").isalnum():
        raise ValueError("view and source names must be simple SQL identifiers")
    con.execute(f"""
        CREATE OR REPLACE TEMP VIEW {view_name} AS
        SELECT source.* FROM {source_name} source
        JOIN regular_season_games regular_game
          ON regular_game.game_id = source.game_id
         AND regular_game.season = source.season
    """)


def create_deduped_regular_shifts(con: duckdb.DuckDBPyConnection, source_name: str = "shifts") -> None:
    """Cache type-517 regular-season shifts after applying the established identity dedupe."""
    if not source_name.replace("_", "").isalnum():
        raise ValueError("source name must be a simple SQL identifier")
    con.execute(f"""
        CREATE OR REPLACE TEMP TABLE regular_shifts_dedup AS
        SELECT sh.* FROM {source_name} sh
        JOIN regular_season_games rg
          ON rg.game_id = sh.game_id AND rg.season = sh.season
        WHERE sh.type_code = 517 AND sh.season IN {SEASONS_SQL}
        QUALIFY ROW_NUMBER() OVER (
            PARTITION BY sh.game_id, sh.player_id, sh.period, sh.start_time, sh.end_time
            ORDER BY sh.shift_id
        ) = 1
    """)


def open_con() -> duckdb.DuckDBPyConnection:
    con = duckdb.connect(":memory:")
    con.execute(f"CREATE VIEW games AS SELECT * FROM read_parquet('{_glob('games')}', union_by_name=true)")
    _started = perf_counter()
    create_regular_season_games(con)
    for t in ["events", "shifts", "player_game_stats", "goalie_game_stats"]:
        con.execute(
            f"CREATE VIEW raw_{t} AS SELECT * FROM read_parquet('{_glob(t)}', union_by_name=true)"
        )
        create_regular_season_view(con, t, f"raw_{t}")
    print(f"[fits] regular-season source views: {perf_counter() - _started:.2f}s", flush=True)
    _started = perf_counter()
    create_deduped_regular_shifts(con, "raw_shifts")
    print(f"[fits] filter/deduplicate regular shifts once: {perf_counter() - _started:.2f}s", flush=True)
    for t in ["moneypuck_shots", "moneypuck_gamelevel_goalies"]:
        con.execute(
            f"CREATE VIEW {t} AS SELECT * FROM read_parquet('{_glob(t)}', union_by_name=true)"
        )
    return con


def build_state_views(con: duckdb.DuckDBPyConnection) -> None:
    """ev: regular-season, non-shootout events joined to games, with an absolute
    game-clock second. toi_rows: that same event stream expanded into per-interval,
    per-team-perspective rows (dt = seconds until the next event) -- the TOI
    denominator for every per-60 rate. team_ev: the same events from the
    *event-owner's* perspective (the team that did the shot/hit/penalty/etc),
    for numerators."""
    # home_score/away_score are only populated by the NHL API on the 'goal' event
    # itself (NULL on every other row) -- rebuild a running score from cumulative
    # goal counts. Two versions, since "the score state of this event" and "the
    # score state of the interval that follows it" are different moments:
    #  - _pre (exclusive of the current row): the score BEFORE this event happened.
    #    Used to classify the event itself -- a goal is scored *by* the trailing/
    #    leading/tied team as of just before it goes in, not after.
    #  - _post (inclusive of the current row): the score once this event has
    #    happened. Used for the TOI interval that runs from this event to the next,
    #    since that interval's game state does reflect this event's own goal.
    con.execute(f"""
        CREATE TEMP TABLE ev AS
        SELECT e.*, g.season AS g_season, g.home_team_id, g.away_team_id,
            CASE WHEN e.period <= 3
                 THEN (e.period - 1) * 1200
                      + CAST(split_part(e.time_in_period, ':', 1) AS INT) * 60
                      + CAST(split_part(e.time_in_period, ':', 2) AS INT)
                 ELSE 3600
                      + CAST(split_part(e.time_in_period, ':', 1) AS INT) * 60
                      + CAST(split_part(e.time_in_period, ':', 2) AS INT)
            END AS abs_seconds,
            COALESCE(SUM(CASE WHEN e.type_desc_key = 'goal' AND e.event_owner_team_id = g.home_team_id THEN 1 ELSE 0 END)
                OVER (PARTITION BY e.game_id ORDER BY e.period, e.sort_order
                      ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING), 0) AS home_score_pre,
            COALESCE(SUM(CASE WHEN e.type_desc_key = 'goal' AND e.event_owner_team_id = g.away_team_id THEN 1 ELSE 0 END)
                OVER (PARTITION BY e.game_id ORDER BY e.period, e.sort_order
                      ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING), 0) AS away_score_pre,
            SUM(CASE WHEN e.type_desc_key = 'goal' AND e.event_owner_team_id = g.home_team_id THEN 1 ELSE 0 END)
                OVER (PARTITION BY e.game_id ORDER BY e.period, e.sort_order
                      ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS home_score_post,
            SUM(CASE WHEN e.type_desc_key = 'goal' AND e.event_owner_team_id = g.away_team_id THEN 1 ELSE 0 END)
                OVER (PARTITION BY e.game_id ORDER BY e.period, e.sort_order
                      ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS away_score_post
        FROM events e
        JOIN games g ON g.game_id = e.game_id
        WHERE g.game_type = 2 AND g.season IN {SEASONS_SQL} AND e.period_type != 'SO'
    """)

    con.execute("""
        CREATE TEMP TABLE intervals AS
        SELECT game_id, g_season AS season, period, home_team_id, away_team_id,
            home_skaters, away_skaters, home_goalie_in, away_goalie_in,
            home_score_post AS home_score, away_score_post AS away_score,
            abs_seconds AS start_abs,
            LEAD(abs_seconds) OVER (PARTITION BY game_id ORDER BY abs_seconds, sort_order) - abs_seconds AS dt
        FROM ev
    """)

    con.execute("""
        CREATE TEMP TABLE toi_rows AS
        SELECT season, game_id, period, home_team_id AS team_id, start_abs,
            home_skaters AS own_skaters, away_skaters AS opp_skaters,
            home_goalie_in AS own_goalie_in, away_goalie_in AS opp_goalie_in,
            home_score AS own_score, away_score AS opp_score, dt
        FROM intervals WHERE dt IS NOT NULL AND dt > 0 AND dt <= 1200
        UNION ALL
        SELECT season, game_id, period, away_team_id AS team_id, start_abs,
            away_skaters AS own_skaters, home_skaters AS opp_skaters,
            away_goalie_in AS own_goalie_in, home_goalie_in AS opp_goalie_in,
            away_score AS own_score, home_score AS opp_score, dt
        FROM intervals WHERE dt IS NOT NULL AND dt > 0 AND dt <= 1200
    """)

    con.execute(f"""
        CREATE TEMP VIEW toi_state AS
        SELECT *, {STATE_CASE} AS state, {SCORE_CASE} AS score_state, {STATE_GROUP_CASE} AS state_group
        FROM toi_rows
    """)

    con.execute("""
        CREATE TEMP VIEW team_ev AS
        SELECT e.*,
            CASE WHEN e.event_owner_team_id = e.home_team_id THEN e.home_skaters ELSE e.away_skaters END AS own_skaters,
            CASE WHEN e.event_owner_team_id = e.home_team_id THEN e.away_skaters ELSE e.home_skaters END AS opp_skaters,
            CASE WHEN e.event_owner_team_id = e.home_team_id THEN e.home_goalie_in ELSE e.away_goalie_in END AS own_goalie_in,
            CASE WHEN e.event_owner_team_id = e.home_team_id THEN e.away_goalie_in ELSE e.home_goalie_in END AS opp_goalie_in,
            CASE WHEN e.event_owner_team_id = e.home_team_id THEN e.home_score_pre ELSE e.away_score_pre END AS own_score,
            CASE WHEN e.event_owner_team_id = e.home_team_id THEN e.away_score_pre ELSE e.home_score_pre END AS opp_score
        FROM ev e
        WHERE e.event_owner_team_id IS NOT NULL
    """)

    con.execute(f"""
        CREATE TEMP VIEW team_ev_state AS
        SELECT *, {STATE_CASE} AS state, {SCORE_CASE} AS score_state
        FROM team_ev
    """)


# ---------------------------------------------------------------------------
# Generic central + per-season-range aggregator
# ---------------------------------------------------------------------------

def agg(rows, scale: float = 1.0, min_den: float = 1.0) -> dict:
    """rows: (season, *keys, num, den). Returns {key_tuple: {central, range, n, n_seasons, n_seasons_total}}."""
    totals = defaultdict(lambda: [0.0, 0.0])
    per_season = defaultdict(dict)
    for row in rows:
        season = row[0]
        num, den = row[-2] or 0, row[-1] or 0
        key = tuple(row[1:-2])
        totals[key][0] += num
        totals[key][1] += den
        per_season[key][season] = (num, den)
    out = {}
    for key, (tn, td) in totals.items():
        # Gate the pooled central value on the same min_den floor used for the
        # per-season range -- a state/bucket with near-zero real TOI (e.g. 3v3
        # while not tied, which can only exist for an instant before sudden death
        # ends the game) otherwise divides out to a huge, meaningless ratio.
        central = (tn / td * scale) if td >= min_den else None
        season_vals = [n / d * scale for n, d in per_season[key].values() if d >= min_den]
        rng = [min(season_vals), max(season_vals)] if season_vals else None
        out[key_to_str(key)] = {
            "central": round(central, 5) if central is not None else None,
            "range": [round(v, 5) for v in rng] if rng else None,
            "n": int(td) if scale != 1.0 or td == int(td) else td,
            "n_seasons": len(season_vals),
            "n_seasons_total": len(per_season[key]),
        }
    return out


def key_to_str(key: tuple) -> str:
    return "/".join(str(k) for k in key) if key else "all"


# ---------------------------------------------------------------------------
# 1. Shot attempts per 60 by state and score state
# ---------------------------------------------------------------------------

def attempts_per_60(con) -> dict:
    num = con.execute("""
        SELECT season, state, score_state, COUNT(*) AS n
        FROM team_ev_state
        WHERE type_desc_key IN ('shot-on-goal', 'missed-shot', 'blocked-shot', 'goal')
        GROUP BY 1, 2, 3
    """).fetchall()
    den = con.execute("""
        SELECT season, state, score_state, SUM(dt) AS toi
        FROM toi_state GROUP BY 1, 2, 3
    """).fetchall()
    return _join_num_den_by_state_score(num, den, scale=3600.0, min_den=3600.0)


def _join_num_den_by_state_score(num_rows, den_rows, scale, min_den):
    den_map = {(s, st, sc): toi for s, st, sc, toi in den_rows}
    rows = []
    seen = set()
    for season, state, score_state, n in num_rows:
        toi = den_map.get((season, state, score_state), 0.0)
        rows.append((season, state, score_state, n, toi))
        seen.add((season, state, score_state))
    # states with zero attempts but real TOI still matter (e.g. 5v3 is rare but real)
    for (season, state, score_state), toi in den_map.items():
        if (season, state, score_state) not in seen:
            rows.append((season, state, score_state, 0, toi))
    return agg(rows, scale=scale, min_den=min_den)


# ---------------------------------------------------------------------------
# 2. Blocked / missed share of attempts, by state
# ---------------------------------------------------------------------------

def block_miss_share(con) -> dict:
    rows = con.execute("""
        SELECT season, state,
            SUM(CASE WHEN type_desc_key = 'blocked-shot' THEN 1 ELSE 0 END) AS blocked,
            SUM(CASE WHEN type_desc_key = 'missed-shot' THEN 1 ELSE 0 END) AS missed,
            COUNT(*) AS total
        FROM team_ev_state
        WHERE type_desc_key IN ('shot-on-goal', 'missed-shot', 'blocked-shot', 'goal')
        GROUP BY 1, 2
    """).fetchall()
    blocked_rows = [(s, state, blocked, total) for s, state, blocked, missed, total in rows]
    missed_rows = [(s, state, missed, total) for s, state, blocked, missed, total in rows]
    position_rows = con.execute("""
        SELECT te.g_season AS season, te.state,
            CASE WHEN pgs.position='D' THEN 'D' ELSE 'F' END AS position,
            SUM(CASE WHEN te.type_desc_key='blocked-shot' THEN 1 ELSE 0 END) AS blocked,
            SUM(CASE WHEN te.type_desc_key='missed-shot' THEN 1 ELSE 0 END) AS missed,
            COUNT(*) AS total
        FROM team_ev_state te JOIN player_game_stats pgs
          ON pgs.game_id=te.game_id AND pgs.player_id=te.shooting_player_id
        WHERE te.type_desc_key IN ('shot-on-goal','missed-shot','blocked-shot','goal') AND pgs.position != 'G'
        GROUP BY 1,2,3
    """).fetchall()
    return {
        "blocked_share": agg(blocked_rows, min_den=100),
        "missed_share": agg(missed_rows, min_den=100),
        "blocked_share_by_position": agg([(s, st, pos, blocked, total) for s, st, pos, blocked, missed, total in position_rows], min_den=100),
        "missed_share_by_position": agg([(s, st, pos, missed, total) for s, st, pos, blocked, missed, total in position_rows], min_den=100),
    }


# ---------------------------------------------------------------------------
# 3. D vs F share of attempts (NHL pbp, via shooter's game position)
# ---------------------------------------------------------------------------

def d_vs_f_share(con) -> dict:
    rows = con.execute("""
        SELECT te.g_season AS season,
            SUM(CASE WHEN pgs.position = 'D' THEN 1 ELSE 0 END) AS d_attempts,
            COUNT(*) AS total
        FROM team_ev te
        JOIN player_game_stats pgs
          ON pgs.game_id = te.game_id AND pgs.player_id = te.shooting_player_id
        WHERE te.type_desc_key IN ('shot-on-goal', 'missed-shot', 'blocked-shot', 'goal')
        GROUP BY 1
    """).fetchall()
    return agg([(s, d, t) for s, d, t in rows], min_den=500)


# ---------------------------------------------------------------------------
# 4. Danger tiers (MoneyPuck xG bins) + goal rate per tier/type/state + rebounds
# ---------------------------------------------------------------------------

def danger_tiers(con) -> dict:
    con.execute(f"""
        CREATE TEMP VIEW mp AS
        SELECT *,
            CASE WHEN awayEmptyNet = 1 OR homeEmptyNet = 1 THEN 'empty_net'
                 WHEN homeSkatersOnIce = awaySkatersOnIce AND homeSkatersOnIce = 5 THEN '5v5'
                 WHEN (isHomeTeam = 1 AND homeSkatersOnIce = 5 AND awaySkatersOnIce = 4)
                   OR (isHomeTeam = 0 AND awaySkatersOnIce = 5 AND homeSkatersOnIce = 4) THEN '5v4'
                 WHEN (isHomeTeam = 1 AND homeSkatersOnIce = 4 AND awaySkatersOnIce = 5)
                   OR (isHomeTeam = 0 AND awaySkatersOnIce = 4 AND homeSkatersOnIce = 5) THEN '4v5'
                 WHEN homeSkatersOnIce = awaySkatersOnIce AND homeSkatersOnIce = 4 THEN '4v4'
                 WHEN homeSkatersOnIce = awaySkatersOnIce AND homeSkatersOnIce = 3 THEN '3v3'
                 WHEN (isHomeTeam = 1 AND homeSkatersOnIce = 5 AND awaySkatersOnIce = 3)
                   OR (isHomeTeam = 0 AND awaySkatersOnIce = 5 AND homeSkatersOnIce = 3) THEN '5v3'
                 ELSE 'other' END AS state,
            CASE WHEN shotRebound = 1 THEN 'rebound'
                 WHEN shotRush = 1 THEN 'rush'
                 ELSE 'other' END AS context
        FROM moneypuck_shots
        WHERE isPlayoffGame = 0 AND season IN {SEASONS_SQL} AND xGoal IS NOT NULL
    """)

    edges = con.execute("""
        SELECT quantile_cont(xGoal, [0.2, 0.4, 0.6, 0.8]) FROM mp
    """).fetchone()[0]
    e1, e2, e3, e4 = edges
    tier_case = f"""
        CASE WHEN xGoal < {e1} THEN 'very_low'
             WHEN xGoal < {e2} THEN 'low'
             WHEN xGoal < {e3} THEN 'medium'
             WHEN xGoal < {e4} THEN 'high'
             ELSE 'very_high' END
    """
    con.execute(f"CREATE TEMP VIEW mp_tier AS SELECT *, {tier_case} AS tier FROM mp")

    share_rows = con.execute("""
        SELECT season, state, context, tier, COUNT(*) AS n,
            SUM(COUNT(*)) OVER (PARTITION BY season, state, context) AS total
        FROM mp_tier GROUP BY season, state, context, tier
    """).fetchall()
    share = agg([(s, st, ctx, tier, n, tot) for s, st, ctx, tier, n, tot in share_rows], min_den=50)

    position_rows = con.execute(f"""
        SELECT mp.season, mp.state, CASE WHEN pgs.position='D' THEN 'D' ELSE 'F' END AS position,
            CASE WHEN mp.shotRebound = 1 THEN 'rebound'
                 WHEN mp.shotRush = 1 THEN 'rush' ELSE 'other' END AS context,
            CASE WHEN mp.xGoal < {e1} THEN 'very_low'
                 WHEN mp.xGoal < {e2} THEN 'low'
                 WHEN mp.xGoal < {e3} THEN 'medium'
                 WHEN mp.xGoal < {e4} THEN 'high' ELSE 'very_high' END AS tier,
            COUNT(*) AS n,
            SUM(COUNT(*)) OVER (PARTITION BY mp.season, mp.state, CASE WHEN pgs.position='D' THEN 'D' ELSE 'F' END,
                CASE WHEN mp.shotRebound = 1 THEN 'rebound' WHEN mp.shotRush = 1 THEN 'rush' ELSE 'other' END) AS total
        FROM mp
        JOIN (SELECT season, player_id, CASE WHEN position='D' THEN 'D' ELSE 'F' END AS position
              FROM player_game_stats WHERE position != 'G' GROUP BY 1,2,3) pgs
          ON pgs.season=mp.season AND pgs.player_id=mp.shooterPlayerId
        WHERE pgs.position != 'G'
        GROUP BY 1,2,3,4,5
    """).fetchall()
    share_by_position = agg([(s, st, pos, ctx, tier, n, total)
        for s, st, pos, ctx, tier, n, total in position_rows], min_den=50)

    shot_type_rows = con.execute(f"""
        SELECT mp.season, CASE WHEN pgs.position='D' THEN 'D' ELSE 'F' END AS position,
            CASE WHEN UPPER(mp.shotType) LIKE '%WRIST%' THEN 'wrist'
                 WHEN UPPER(mp.shotType) LIKE '%SNAP%' THEN 'snap'
                 WHEN UPPER(mp.shotType) LIKE '%SLAP%' THEN 'slap'
                 WHEN UPPER(mp.shotType) LIKE '%BACK%' THEN 'backhand'
                 WHEN UPPER(mp.shotType) LIKE '%TIP%' OR UPPER(mp.shotType) LIKE '%DEFLECT%' THEN 'tip'
                 ELSE NULL END AS shot_type,
            COUNT(*) AS n
        FROM mp JOIN (SELECT season, player_id, CASE WHEN position='D' THEN 'D' ELSE 'F' END AS position
              FROM player_game_stats WHERE position != 'G' GROUP BY 1,2,3) pgs
          ON pgs.season=mp.season AND pgs.player_id=mp.shooterPlayerId
        WHERE pgs.position != 'G' AND mp.shotType IS NOT NULL
        GROUP BY 1,2,3 HAVING shot_type IS NOT NULL
    """).fetchall()
    type_mix = agg([(s, pos, typ, n, sum(x[3] for x in shot_type_rows if x[0] == s and x[1] == pos))
        for s, pos, typ, n in shot_type_rows], min_den=50)

    goalrate_rows = con.execute("""
        SELECT season, state,
            CASE WHEN UPPER(shotType) LIKE '%WRIST%' THEN 'WRIST'
                 WHEN UPPER(shotType) LIKE '%SNAP%' THEN 'SNAP'
                 WHEN UPPER(shotType) LIKE '%SLAP%' THEN 'SLAP'
                 WHEN UPPER(shotType) LIKE '%BACK%' THEN 'BACK'
                 WHEN UPPER(shotType) LIKE '%TIP%' OR UPPER(shotType) LIKE '%DEFLECT%' THEN 'TIP'
                 ELSE NULL END AS shot_type, tier,
            SUM(goal) AS goals, COUNT(*) AS on_net
        FROM mp_tier
        WHERE shotWasOnGoal = 1 AND shotType IS NOT NULL
        GROUP BY 1, 2, 3, 4 HAVING shot_type IS NOT NULL
    """).fetchall()
    goal_rate = agg([(s, st, typ, tier, g, n) for s, st, typ, tier, g, n in goalrate_rows], min_den=30)
    goalrate_position_rows = con.execute("""
        SELECT mp.season, mp.state,
            CASE WHEN pgs.position='D' THEN 'D' ELSE 'F' END AS position,
            CASE WHEN UPPER(mp.shotType) LIKE '%WRIST%' THEN 'WRIST'
                 WHEN UPPER(mp.shotType) LIKE '%SNAP%' THEN 'SNAP'
                 WHEN UPPER(mp.shotType) LIKE '%SLAP%' THEN 'SLAP'
                 WHEN UPPER(mp.shotType) LIKE '%BACK%' THEN 'BACK'
                 WHEN UPPER(mp.shotType) LIKE '%TIP%' OR UPPER(mp.shotType) LIKE '%DEFLECT%' THEN 'TIP'
                 ELSE NULL END AS shot_type, mp.tier,
            SUM(mp.goal) AS goals, COUNT(*) AS on_net
        FROM mp_tier mp JOIN (
            SELECT season, player_id, position FROM player_game_stats WHERE position != 'G' GROUP BY 1,2,3
        ) pgs ON pgs.season=mp.season AND pgs.player_id=mp.shooterPlayerId
        WHERE mp.shotWasOnGoal = 1 AND mp.shotType IS NOT NULL
        GROUP BY 1,2,3,4,5 HAVING shot_type IS NOT NULL
    """).fetchall()
    goal_rate_by_position = agg([(s, st, pos, typ, tier, g, n)
        for s, st, pos, typ, tier, g, n in goalrate_position_rows], min_den=30)

    rebound_rows = con.execute("""
        SELECT season,
            SUM(CASE WHEN shotWasOnGoal = 1 AND goal = 0 THEN shotGeneratedRebound ELSE 0 END) AS reb,
            SUM(CASE WHEN shotWasOnGoal = 1 AND goal = 0 THEN 1 ELSE 0 END) AS saves
        FROM mp GROUP BY 1
    """).fetchall()
    rebound_rate = agg([(s, r, n) for s, r, n in rebound_rows], min_den=500)

    return {
        "tier_edges_xg": {"very_low_lt": e1, "low_lt": e2, "medium_lt": e3, "high_lt": e4},
        "share_per_tier": share,
        "share_per_tier_by_position": share_by_position,
        "shot_type_mix_by_position": type_mix,
        "goal_rate_per_tier": goal_rate,
        "goal_rate_per_tier_by_position": goal_rate_by_position,
        "rebound_rate_after_save": rebound_rate,
    }


# ---------------------------------------------------------------------------
# 5. Assists: assisted-goal share, D share of assists, A1 vs A2 share
# ---------------------------------------------------------------------------

def assists(con) -> dict:
    rows = con.execute("""
        SELECT g_season AS season,
            SUM(CASE WHEN assist1_player_id IS NOT NULL THEN 1 ELSE 0 END) AS assisted,
            COUNT(*) AS goals
        FROM team_ev WHERE type_desc_key = 'goal' GROUP BY 1
    """).fetchall()
    assisted_share = agg([(s, a, g) for s, a, g in rows], min_den=100)

    d_a1 = con.execute("""
        SELECT te.g_season AS season,
            SUM(CASE WHEN pgs.position = 'D' THEN 1 ELSE 0 END) AS d_assists, COUNT(*) AS total
        FROM team_ev te
        JOIN player_game_stats pgs ON pgs.game_id = te.game_id AND pgs.player_id = te.assist1_player_id
        WHERE te.type_desc_key = 'goal' AND te.assist1_player_id IS NOT NULL
        GROUP BY 1
    """).fetchall()
    d_a2 = con.execute("""
        SELECT te.g_season AS season,
            SUM(CASE WHEN pgs.position = 'D' THEN 1 ELSE 0 END) AS d_assists, COUNT(*) AS total
        FROM team_ev te
        JOIN player_game_stats pgs ON pgs.game_id = te.game_id AND pgs.player_id = te.assist2_player_id
        WHERE te.type_desc_key = 'goal' AND te.assist2_player_id IS NOT NULL
        GROUP BY 1
    """).fetchall()
    # A1 vs A2 share of *individual assists handed out* (not of goals -- every
    # assisted goal has an A1, so A1-count/assisted-goal-count is trivially 1).
    a1_count = con.execute("""
        SELECT g_season AS season,
            SUM(CASE WHEN assist1_player_id IS NOT NULL THEN 1 ELSE 0 END) AS a1,
            SUM(CASE WHEN assist1_player_id IS NOT NULL THEN 1 ELSE 0 END)
              + SUM(CASE WHEN assist2_player_id IS NOT NULL THEN 1 ELSE 0 END) AS total_assists
        FROM team_ev WHERE type_desc_key = 'goal' GROUP BY 1
    """).fetchall()

    # data-based cross-check (replaces a memorized reference): total individual
    # assists handed out per goal scored. Every goal has 0-1 A1 and 0-1 A2, so
    # this ratio must land in (0, 2]; publicly reported NHL assists-per-goal
    # historically runs ~1.6-1.7.
    assists_per_goal = con.execute("""
        SELECT g_season AS season,
            SUM(CASE WHEN assist1_player_id IS NOT NULL THEN 1 ELSE 0 END)
              + SUM(CASE WHEN assist2_player_id IS NOT NULL THEN 1 ELSE 0 END) AS total_assists,
            COUNT(*) AS goals
        FROM team_ev WHERE type_desc_key = 'goal' GROUP BY 1
    """).fetchall()

    return {
        "assisted_goal_share": assisted_share,
        "d_share_of_primary_assists": agg([(s, d, t) for s, d, t in d_a1], min_den=100),
        "d_share_of_secondary_assists": agg([(s, d, t) for s, d, t in d_a2], min_den=100),
        "primary_share_of_assists": agg([(s, a1, tot) for s, a1, tot in a1_count], min_den=100),
        "assists_per_goal": agg([(s, a, g) for s, a, g in assists_per_goal], min_den=100),
    }


# ---------------------------------------------------------------------------
# 6. Shift length distributions (F and D) + TOI share by rank
# ---------------------------------------------------------------------------

def shift_lengths(con) -> dict:
    # NHL stats' shift-chart feed double-logs ~0.17% of real (type_code=517)
    # shifts under adjacent shift_numbers (same player/period/start/end, two
    # different shift_ids) -- a known D2b finding (PROGRESS.md). Dedupe on the
    # actual identity (game, player, period, start, end), not shift_number.
    con.execute("""
        CREATE TEMP VIEW real_shifts AS
        SELECT sh.season, sh.player_id, sh.game_id,
            CAST(split_part(sh.duration, ':', 1) AS INT) * 60
              + CAST(split_part(sh.duration, ':', 2) AS INT) AS dur_sec,
            pgs.position
        FROM regular_shifts_dedup sh
        JOIN player_game_stats pgs ON pgs.game_id = sh.game_id AND pgs.player_id = sh.player_id
        WHERE sh.season IN {seasons}
    """.format(seasons=SEASONS_SQL))

    rows = con.execute("""
        SELECT season,
            CASE WHEN position = 'D' THEN 'D' ELSE 'F' END AS grp,
            AVG(dur_sec) AS mean_dur, COUNT(*) AS n
        FROM real_shifts WHERE position != 'G' GROUP BY 1, 2
    """).fetchall()
    mean_by_group = agg([(s, g, m * n, n) for s, g, m, n in rows], min_den=1000)

    pctiles = con.execute("""
        SELECT CASE WHEN position = 'D' THEN 'D' ELSE 'F' END AS grp,
            quantile_cont(dur_sec, [0.25, 0.5, 0.75]) AS q
        FROM real_shifts WHERE position != 'G' GROUP BY 1
    """).fetchall()

    return {
        "mean_shift_seconds": mean_by_group,
        "percentiles_seconds_p25_p50_p75": {grp: list(q) for grp, q in pctiles},
    }


def toi_share_by_rank(con) -> dict:
    """TOI share by line/pair rank, split by game state (5v5 / PP / PK -- see
    STATE_GROUP_CASE). Shifts carry no situation code, so each real shift
    (type_code=517) is matched via an ASOF join to the team-perspective state
    interval active at the shift's *start* time (same game_id + team_id, nearest
    interval start <= the shift's start) -- a per-shift approximation, not exact
    sub-shift overlap, but shifts (~45-50s) are short relative to how long a
    given state usually persists, so misattribution should be rare and confined
    to shifts that happen to start right at a penalty/strength change.

    5v5 uses the existing F(groups of 3 = lines)/D(groups of 2 = pairs) banding,
    attributed per-shift (by shift start) -- fine for 5v5 since it's the dominant,
    long-lived state and a shift rarely starts 5v5 and crosses into something else.

    PP and PK are short-lived states where that approximation falls apart (shift
    changes often cluster right at a penalty's start/end, so "state at shift
    start" mislabels a lot of mostly-5v5 shifts as PP/PK and dilutes the real
    units across far too many players). Those two use an actual interval-overlap
    join against the PP/PK state intervals instead of a single ASOF match. PP and
    PK rank *all* skaters together (not split by position) in bands of 5 and 4
    respectively, matching how special-teams units are actually deployed (a PP
    unit is 5 skaters together, not ranked forwards and D separately) -- rank 1 =
    PP1/PK1, rank 2 = PP2/PK2."""
    con.execute(f"""
        CREATE TEMP VIEW shifts_abs AS
        SELECT sh.season, sh.game_id, sh.team_id, sh.player_id, pgs.position,
            CASE WHEN sh.period <= 3
                 THEN (sh.period - 1) * 1200
                      + CAST(split_part(sh.start_time, ':', 1) AS INT) * 60
                      + CAST(split_part(sh.start_time, ':', 2) AS INT)
                 ELSE 3600
                      + CAST(split_part(sh.start_time, ':', 1) AS INT) * 60
                      + CAST(split_part(sh.start_time, ':', 2) AS INT)
            END AS start_abs,
            CAST(split_part(sh.duration, ':', 1) AS INT) * 60
              + CAST(split_part(sh.duration, ':', 2) AS INT) AS dur_sec,
            CASE WHEN sh.period <= 3
                 THEN (sh.period - 1) * 1200
                      + CAST(split_part(sh.start_time, ':', 1) AS INT) * 60
                      + CAST(split_part(sh.start_time, ':', 2) AS INT)
                 ELSE 3600
                      + CAST(split_part(sh.start_time, ':', 1) AS INT) * 60
                      + CAST(split_part(sh.start_time, ':', 2) AS INT)
            END
            + CAST(split_part(sh.duration, ':', 1) AS INT) * 60
            + CAST(split_part(sh.duration, ':', 2) AS INT) AS end_abs
        FROM regular_shifts_dedup sh
        JOIN player_game_stats pgs ON pgs.game_id = sh.game_id AND pgs.player_id = sh.player_id
        WHERE sh.season IN {SEASONS_SQL} AND pgs.position != 'G'
    """)

    con.execute("""
        CREATE TEMP VIEW shifts_state AS
        SELECT s.*, t.state_group
        FROM shifts_abs s
        ASOF JOIN toi_state t
          ON s.game_id = t.game_id AND s.team_id = t.team_id AND s.start_abs >= t.start_abs
    """)

    con.execute("""
        CREATE TEMP VIEW player_state_toi AS
        SELECT season, game_id, team_id, player_id, position, state_group, SUM(dur_sec) AS toi_sec
        FROM shifts_state GROUP BY 1, 2, 3, 4, 5, 6
    """)

    fivev5_rows = con.execute("""
        WITH ev5 AS (SELECT * FROM player_state_toi WHERE state_group = '5v5'),
        ranked AS (
            SELECT *,
                CAST(CEIL(RANK() OVER (PARTITION BY game_id, team_id, position = 'D' ORDER BY toi_sec DESC)
                          / (CASE WHEN position = 'D' THEN 2.0 ELSE 3.0 END)) AS INT) AS rank_group,
                SUM(toi_sec) OVER (PARTITION BY game_id, team_id, position = 'D') AS grp_total
            FROM ev5
        )
        SELECT season, CASE WHEN position = 'D' THEN 'D' ELSE 'F' END AS grp, rank_group,
            SUM(toi_sec) AS num, SUM(grp_total) AS den
        FROM ranked WHERE rank_group <= 4 GROUP BY 1, 2, 3
    """).fetchall()
    fivev5 = agg([(s, g, r, n, d) for s, g, r, n, d in fivev5_rows], min_den=10000)

    # exact overlap join for PP/PK: sum(overlap seconds) between every shift and
    # every PP/PK state interval in the same game+team.
    con.execute("""
        CREATE TEMP VIEW special_teams_intervals AS
        SELECT game_id, team_id, state_group, start_abs, start_abs + dt AS end_abs
        FROM toi_state WHERE state_group IN ('PP', 'PK')
    """)
    con.execute("""
        CREATE TEMP VIEW player_special_teams_toi AS
        SELECT s.season, s.game_id, s.team_id, s.player_id, i.state_group,
            SUM(GREATEST(0, LEAST(s.end_abs, i.end_abs) - GREATEST(s.start_abs, i.start_abs))) AS toi_sec
        FROM shifts_abs s
        JOIN special_teams_intervals i
          ON s.game_id = i.game_id AND s.team_id = i.team_id
         AND s.start_abs < i.end_abs AND s.end_abs > i.start_abs
        GROUP BY 1, 2, 3, 4, 5
        HAVING SUM(GREATEST(0, LEAST(s.end_abs, i.end_abs) - GREATEST(s.start_abs, i.start_abs))) > 0
    """)

    def _unit_rows(state_group: str, band_size: float):
        return con.execute(f"""
            WITH st AS (SELECT * FROM player_special_teams_toi WHERE state_group = '{state_group}'),
            ranked AS (
                SELECT *,
                    CAST(CEIL(RANK() OVER (PARTITION BY game_id, team_id ORDER BY toi_sec DESC) / {band_size}) AS INT) AS unit,
                    SUM(toi_sec) OVER (PARTITION BY game_id, team_id) AS team_total
                FROM st
            )
            SELECT season, unit, SUM(toi_sec) AS num, SUM(team_total) AS den
            FROM ranked WHERE unit <= 2 GROUP BY 1, 2
        """).fetchall()

    pp_rows = _unit_rows("PP", 5.0)
    pk_rows = _unit_rows("PK", 4.0)
    pp = agg([(s, f"PP{u}", n, d) for s, u, n, d in pp_rows], min_den=2000)
    pk = agg([(s, f"PK{u}", n, d) for s, u, n, d in pk_rows], min_den=2000)

    return {"5v5": fivev5, "special_teams": {**pp, **pk}}


# ---------------------------------------------------------------------------
# 7. Faceoffs, penalties/fights/PP, hits/TK/GV/blocks
# ---------------------------------------------------------------------------

def faceoffs(con) -> dict:
    per_game = con.execute("""
        SELECT g_season AS season, game_id, COUNT(*) AS n
        FROM team_ev WHERE type_desc_key = 'faceoff' GROUP BY 1, 2
    """).fetchall()
    games_total = defaultdict(lambda: [0, 0])
    for season, game_id, n in per_game:
        games_total[season][0] += n
        games_total[season][1] += 1
    per_game_rows = [(s, n, cnt) for s, (n, cnt) in games_total.items()]
    per_game_agg = agg([(s, n, cnt) for s, n, cnt in per_game_rows], min_den=20)

    zone = con.execute("""
        SELECT g_season AS season, zone_code, COUNT(*) AS n,
            SUM(COUNT(*)) OVER (PARTITION BY g_season) AS total
        FROM team_ev WHERE type_desc_key = 'faceoff' AND zone_code IS NOT NULL
        GROUP BY 1, 2
    """).fetchall()
    zone_mix = agg([(s, z, n, tot) for s, z, n, tot in zone], min_den=1000)

    # one 'faceoff' event per draw, owned by the WINNING team -- so this count
    # is already the game total, not a per-team figure.
    return {"faceoffs_per_game_total": per_game_agg, "zone_mix": zone_mix}


def penalties(con) -> dict:
    per60 = con.execute("""
        SELECT season, state, COUNT(*) AS n
        FROM team_ev_state
        WHERE type_desc_key = 'penalty' AND penalty_type_code IN ('MIN', 'MAJ')
          AND penalty_desc_key != 'fighting'
        GROUP BY 1, 2
    """).fetchall()
    den = con.execute("SELECT season, state, SUM(dt) AS toi FROM toi_state GROUP BY 1, 2").fetchall()
    pen_per60 = _join_num_den_by_state_score(
        [(s, st, 'all', n) for s, st, n in per60],
        [(s, st, 'all', toi) for s, st, toi in den],
        scale=3600.0, min_den=3600.0,
    )

    game_count_per_season = con.execute(
        f"SELECT season, COUNT(*) FROM games WHERE game_type=2 AND season IN {SEASONS_SQL} GROUP BY 1"
    ).fetchall()
    gcount = dict(game_count_per_season)

    # Net PP opportunities: pair off penalties that land on BOTH teams at the same
    # instant (coincidental/offsetting minors -- these produce 4v4, not a PP for
    # either side) before counting what's left as a real opportunity. E.g. one
    # penalty each at the same moment offsets completely (0 net PP); two on one
    # side and one on the other nets to exactly one PP for the short side, with
    # one pair offsetting.
    net_pp = con.execute("""
        WITH pen AS (
            SELECT game_id, g_season AS season, abs_seconds,
                SUM(CASE WHEN event_owner_team_id = home_team_id THEN 1 ELSE 0 END) AS home_pens,
                SUM(CASE WHEN event_owner_team_id = away_team_id THEN 1 ELSE 0 END) AS away_pens
            FROM ev
            WHERE type_desc_key = 'penalty' AND penalty_type_code IN ('MIN', 'MAJ')
              AND penalty_desc_key != 'fighting'
            GROUP BY 1, 2, 3
        )
        SELECT season, game_id,
            SUM(GREATEST(home_pens - LEAST(home_pens, away_pens), 0)) AS pp_for_away,
            SUM(GREATEST(away_pens - LEAST(home_pens, away_pens), 0)) AS pp_for_home
        FROM pen GROUP BY 1, 2
    """).fetchall()
    net_pp_per_season = defaultdict(float)
    for season, game_id, pp_for_away, pp_for_home in net_pp:
        net_pp_per_season[season] += pp_for_away + pp_for_home
    pp_opps_per_team_per_game = agg(
        [(s, total, gcount[s] * 2) for s, total in net_pp_per_season.items()], min_den=100
    )

    # PP conversion uses the same regular-season seasons and the same net
    # opportunity count above. Count goals scored at an event state where the
    # scoring side has a skater advantage (excluding empty-net situations).
    pp_goals = con.execute("""
        SELECT g_season, COUNT(*) AS goals
        FROM team_ev
        WHERE type_desc_key = 'goal'
          AND own_goalie_in = 1 AND opp_goalie_in = 1
          AND own_skaters > opp_skaters AND own_skaters >= 4
        GROUP BY 1
    """).fetchall()
    pp_goals_per_season = dict(pp_goals)
    pp_conversion = agg(
        [(season, pp_goals_per_season.get(season, 0), opportunities)
            for season, opportunities in net_pp_per_season.items()],
        min_den=100,
    )

    fights = con.execute("""
        SELECT season, COUNT(*) / 2.0 AS fights
        FROM team_ev_state
        WHERE type_desc_key = 'penalty' AND penalty_desc_key = 'fighting'
        GROUP BY 1
    """).fetchall()
    fights_per_game = agg([(s, f, gcount[s]) for s, f in fights], min_den=20)

    type_mix = con.execute("""
        SELECT season, penalty_type_code, COUNT(*) AS n,
            SUM(COUNT(*)) OVER (PARTITION BY season) AS total
        FROM team_ev WHERE type_desc_key = 'penalty' AND penalty_type_code IS NOT NULL
        GROUP BY 1, 2
    """).fetchall()
    pen_type_mix = agg([(s, t, n, tot) for s, t, n, tot in type_mix], min_den=500)

    return {
        "penalties_per_60_by_state": pen_per60,
        "pp_opportunities_per_team_per_game": pp_opps_per_team_per_game,
        "pp_conversion_rate": pp_conversion,
        "fights_per_game_league_wide": fights_per_game,
        "penalty_type_mix": pen_type_mix,
    }


def other_events(con) -> dict:
    counts = con.execute("""
        SELECT season, type_desc_key, COUNT(*) AS n
        FROM team_ev WHERE type_desc_key IN ('hit', 'giveaway', 'takeaway', 'blocked-shot')
        GROUP BY 1, 2
    """).fetchall()
    toi_total = con.execute("SELECT season, SUM(dt) AS toi FROM toi_rows GROUP BY 1").fetchall()
    toi_map = dict(toi_total)
    rows_by_type = defaultdict(list)
    for season, typ, n in counts:
        rows_by_type[typ].append((season, n, toi_map[season]))
    return {typ: agg(rows, scale=3600.0, min_den=3600.0 * 500) for typ, rows in rows_by_type.items()}


def calibration_targets(con, penalty_data: dict, ot_data: dict, empty_net_data: dict,
        danger_data: dict, shift_data: dict) -> dict:
    """League-level per-game and goalie targets used by the E2 smoke report."""
    games = dict(con.execute(f"""
        SELECT season, COUNT(*) FROM games
        WHERE game_type = 2 AND season IN {SEASONS_SQL} GROUP BY 1
    """).fetchall())
    totals = con.execute(f"""
        SELECT g.season,
            SUM(CASE WHEN e.type_desc_key = 'goal' AND e.period_type != 'SO' THEN 1 ELSE 0 END) AS goals,
            SUM(CASE WHEN e.type_desc_key IN ('shot-on-goal', 'goal') THEN 1 ELSE 0 END) AS shots
        FROM events e JOIN games g ON g.game_id=e.game_id
        WHERE g.game_type=2 AND g.season IN {SEASONS_SQL} AND e.period_type != 'SO'
        GROUP BY 1
    """).fetchall()
    goals = sum(row[1] or 0 for row in totals)
    shots = sum(row[2] or 0 for row in totals)
    game_total = sum(games.values())

    goalie = con.execute(f"""
        SELECT SUM(gg.shots_against), SUM(gg.goals_against)
        FROM goalie_game_stats gg JOIN games g ON g.game_id=gg.game_id
        WHERE g.game_type=2 AND g.season IN {SEASONS_SQL}
    """).fetchone()
    shots_against, goals_against = (goalie[0] or 0), (goalie[1] or 0)
    pp = penalty_data["pp_conversion_rate"].get("all", {})
    pp_opps = penalty_data["pp_opportunities_per_team_per_game"].get("all", {})
    frequency = ot_data["ot_so_frequency"]
    ot_rate = sum(v.get("central", 0) or 0 for k, v in frequency.items() if k in ("OT", "SO"))
    so_rate = sum(v.get("central", 0) or 0 for k, v in frequency.items() if k == "SO")
    en_target = empty_net_data["en_goals_per_game"]

    tier_values = defaultdict(list)
    for key, value in danger_data["share_per_tier"].items():
        tier = key.rsplit("/", 1)[-1]
        if value.get("central") is not None:
            tier_values[tier].append((value["central"], value.get("n", 0)))
    tier_targets = {}
    for tier, vals in tier_values.items():
        denominator = sum(n for _, n in vals)
        tier_targets[tier] = {"central": round(sum(v*n for v,n in vals)/denominator, 5) if denominator else None,
            "n": denominator}

    toi_rows = con.execute("""
        WITH per_player AS (
            SELECT rs.season, rs.game_id, p.team_id, rs.player_id, rs.position,
                   SUM(rs.dur_sec) AS toi
            FROM real_shifts rs JOIN player_game_stats p
              ON p.game_id=rs.game_id AND p.player_id=rs.player_id
            GROUP BY 1,2,3,4,5
        ), ranked AS (
            SELECT *, ROW_NUMBER() OVER (PARTITION BY season,game_id,team_id,position ORDER BY toi DESC,player_id) AS rank
            FROM per_player
        )
        SELECT season,
            SUM(CASE WHEN position != 'D' AND position != 'G' THEN toi ELSE 0 END) AS f_toi,
            SUM(CASE WHEN position != 'D' AND position != 'G' THEN 1 ELSE 0 END) AS f_players,
            SUM(CASE WHEN position = 'D' THEN toi ELSE 0 END) AS d_toi,
            SUM(CASE WHEN position = 'D' THEN 1 ELSE 0 END) AS d_players,
            SUM(CASE WHEN position = 'D' AND rank <= 2 THEN toi ELSE 0 END) AS top_d_toi,
            SUM(CASE WHEN position = 'D' AND rank <= 2 THEN 1 ELSE 0 END) AS top_d_players
        FROM ranked GROUP BY 1
    """).fetchall()
    toi_targets = {}
    for numerator_index, name in ((1, "F"), (3, "D"), (5, "top_pair_D")):
        numerator = sum(row[numerator_index] or 0 for row in toi_rows)
        player_games = sum(row[numerator_index+1] or 0 for row in toi_rows)
        toi_targets[name] = {"central": round(numerator/player_games, 3) if player_games else None,
            "n": player_games}

    # Per-team-game spread targets. Include zero-event team games so the tail
    # and standard deviation use the same population as the mean/game metrics.
    spread_rows = con.execute(f"""
        WITH team_games AS (
            SELECT game_id, season, home_team_id AS team_id FROM games
            WHERE game_type=2 AND season IN {SEASONS_SQL}
            UNION ALL
            SELECT game_id, season, away_team_id FROM games
            WHERE game_type=2 AND season IN {SEASONS_SQL}
        ), event_totals AS (
            SELECT g.game_id, e.event_owner_team_id AS team_id,
                SUM(CASE WHEN e.type_desc_key IN ('shot-on-goal','goal') AND e.period_type != 'SO' THEN 1 ELSE 0 END) AS shots,
                SUM(CASE WHEN e.type_desc_key='goal' AND e.period_type != 'SO' THEN 1 ELSE 0 END) AS goals
            FROM events e JOIN games g ON g.game_id=e.game_id
            WHERE g.game_type=2 AND g.season IN {SEASONS_SQL}
            GROUP BY 1,2
        ), penalty_counts AS (
            SELECT game_id, abs_seconds,
                SUM(CASE WHEN event_owner_team_id=home_team_id THEN 1 ELSE 0 END) AS hp,
                SUM(CASE WHEN event_owner_team_id=away_team_id THEN 1 ELSE 0 END) AS ap
            FROM ev WHERE type_desc_key='penalty' AND penalty_type_code IN ('MIN','MAJ')
              AND penalty_desc_key != 'fighting'
            GROUP BY 1,2
        ), pp_totals AS (
            SELECT g.game_id, g.home_team_id AS team_id,
                SUM(GREATEST(p.ap - LEAST(p.hp,p.ap),0)) AS pp
            FROM games g JOIN penalty_counts p ON p.game_id=g.game_id
            WHERE g.game_type=2 AND g.season IN {SEASONS_SQL} GROUP BY 1,2
            UNION ALL
            SELECT g.game_id, g.away_team_id,
                SUM(GREATEST(p.hp - LEAST(p.hp,p.ap),0))
            FROM games g JOIN penalty_counts p ON p.game_id=g.game_id
            WHERE g.game_type=2 AND g.season IN {SEASONS_SQL} GROUP BY 1,2
        ), rows AS (
            SELECT tg.game_id,tg.team_id,COALESCE(et.shots,0) shots,COALESCE(et.goals,0) goals,
                COALESCE(pt.pp,0) pp
            FROM team_games tg LEFT JOIN event_totals et USING(game_id,team_id)
            LEFT JOIN pp_totals pt USING(game_id,team_id)
        )
        SELECT 'shots' metric, AVG(shots), STDDEV_SAMP(shots), QUANTILE_CONT(shots,0.05), QUANTILE_CONT(shots,0.95), COUNT(*) FROM rows
        UNION ALL SELECT 'goals', AVG(goals), STDDEV_SAMP(goals), QUANTILE_CONT(goals,0.05), QUANTILE_CONT(goals,0.95), COUNT(*) FROM rows
        UNION ALL SELECT 'pp_opportunities', AVG(pp), STDDEV_SAMP(pp), QUANTILE_CONT(pp,0.05), QUANTILE_CONT(pp,0.95), COUNT(*) FROM rows
    """).fetchall()
    team_game_spread = {row[0]: {
        field: {"central": round(value, 5), "n": row[5]}
        for field, value in (("mean", row[1]), ("standard_deviation", row[2]), ("p05", row[3]), ("p95", row[4]))
    } for row in spread_rows}

    ot_row = con.execute(f"""
        WITH ot_seconds AS (
            SELECT SUM(dt) / 2.0 AS seconds FROM toi_state WHERE state='3v3' AND period >= 4
        ), ot_goals AS (
            SELECT COUNT(*) AS goals FROM team_ev WHERE type_desc_key='goal' AND period_type='OT'
              AND own_skaters=3 AND opp_skaters=3
        ), ot_games AS (
            SELECT COUNT(*) AS games FROM games WHERE game_type=2 AND season IN {SEASONS_SQL}
              AND last_period_type IN ('OT','SO')
        ), ot_decisions AS (
            SELECT COUNT(*) AS games FROM games WHERE game_type=2 AND season IN {SEASONS_SQL}
              AND last_period_type='OT'
        )
        SELECT ot_goals.goals, ot_seconds.seconds, ot_games.games, ot_decisions.games
        FROM ot_goals CROSS JOIN ot_seconds CROSS JOIN ot_games CROSS JOIN ot_decisions
    """).fetchone()
    three_v_three_ot = {
        "goals_per_5_minutes": {"central": round(ot_row[0] * 300 / ot_row[1], 5) if ot_row[1] else None, "n": round(ot_row[1] or 0)},
        # Per-OT scoring rate means OTs decided before shootout / games reaching OT.
        # This includes OT-deciding goals scored on a power play, while the distinct
        # goals-per-five-minutes fit above remains restricted to 3v3 skater states.
        "scoring_rate_per_overtime": {"central": round(ot_row[3] / ot_row[2], 5) if ot_row[2] else None, "n": ot_row[2] or 0},
    }
    production_concentration = production_concentration_targets(con)
    position_targets = skater_position_targets(con)
    final_check_targets = full_season_check_targets(con, penalty_data, ot_data)

    return {
        "goals_per_game_both_teams_regulation_ot": {"central": round(goals / game_total, 5) if game_total else None,
            "n": game_total},
        "shots_on_goal_per_game_both_teams": {"central": round(shots / game_total, 5) if game_total else None,
            "n": game_total},
        "shooting_percentage": {"central": round(goals / shots, 5) if shots else None, "n": shots},
        "save_percentage": {"central": round((shots_against-goals_against) / shots_against, 5) if shots_against else None,
            "n": shots_against},
        "pp_conversion_rate": pp,
        "pp_opportunities_per_team_per_game": pp_opps,
        "pk_rate": {"central": round(1-(pp.get("central") or 0), 5), "n": pp.get("n", 0)},
        "ot_rate": {"central": round(ot_rate, 5), "n": game_total},
        "shootout_rate": {"central": round(so_rate, 5), "n": game_total},
        "empty_net_goals_per_game": en_target,
        "danger_tier_shares": tier_targets,
        "average_player_toi_seconds": toi_targets,
        "mean_shift_seconds": shift_data["mean_shift_seconds"],
        "team_game_spread": team_game_spread,
        "three_v_three_overtime": three_v_three_ot,
        "production_concentration": production_concentration,
        "position_and_star_targets": position_targets,
        "full_season_check": final_check_targets,
    }


def production_concentration_targets(con) -> dict:
    """League point leaders and 100-point counts, normalized to 84 games.

    Eligible player-seasons need 40 GP scaled to the season's regular-season
    games per team (for example, ceil(40 * 56 / 82) = 28 GP in 2020-21).
    """
    rows = con.execute(f"""
        WITH season_game_counts AS (
            SELECT season,
                   COUNT(DISTINCT game_id) * 2.0 / COUNT(DISTINCT team_id) AS team_games
            FROM player_game_stats
            WHERE season IN {SEASONS_SQL}
            GROUP BY season
        ), player_seasons AS (
            SELECT p.season, p.player_id, SUM(p.points) * 84.0 / COUNT(*) AS points_per_84,
                   COUNT(DISTINCT p.game_id) AS games_played,
                   CEIL(40.0 * g.team_games / 82.0) AS minimum_games
            FROM player_game_stats p
            JOIN season_game_counts g USING (season)
            WHERE p.season IN {SEASONS_SQL} AND p.points IS NOT NULL AND p.player_id IS NOT NULL
            GROUP BY p.season, p.player_id, g.team_games
            HAVING COUNT(DISTINCT p.game_id) >= CEIL(40.0 * g.team_games / 82.0)
        ), ranked AS (
            SELECT *, ROW_NUMBER() OVER (PARTITION BY season ORDER BY points_per_84 DESC, player_id) AS rank
            FROM player_seasons
        )
        SELECT season,
            MAX(CASE WHEN rank=1 THEN points_per_84 END) AS p1,
            MAX(CASE WHEN rank=5 THEN points_per_84 END) AS p5,
            MAX(CASE WHEN rank=10 THEN points_per_84 END) AS p10,
            MAX(CASE WHEN rank=25 THEN points_per_84 END) AS p25,
            MAX(CASE WHEN rank=50 THEN points_per_84 END) AS p50,
            SUM(CASE WHEN points_per_84 >= 100 THEN 1 ELSE 0 END) AS players_100_plus
        FROM ranked GROUP BY season ORDER BY season
    """).fetchall()
    per_season = [{
        "season": row[0],
        "points_per_84_games": {"1st": round(row[1], 2), "5th": round(row[2], 2), "10th": round(row[3], 2),
            "25th": round(row[4], 2), "50th": round(row[5], 2)},
        "players_100_plus_per_84_games": int(row[6]),
    } for row in rows]
    return {
        "method": "player season points / player games * 84; minimum GP is ceil(40 * season regular games / 82); rank and 100-point count within each season",
        "league_mean_points_per_84_games": {
            label: round(sum(row[index] for row in rows) / len(rows), 2)
            for label, index in (("1st", 1), ("5th", 2), ("10th", 3), ("25th", 4), ("50th", 5))
        } if rows else {},
        "league_mean_players_100_plus_per_84_games": round(sum(row[6] for row in rows) / len(rows), 2) if rows else None,
        "n_seasons": len(rows),
        "per_season": per_season,
    }


def full_season_check_targets(con, penalty_data: dict, ot_data: dict) -> dict:
    """Targets requested for paired 84-game season calibration checks."""
    qualified = con.execute(f"""
        WITH season_game_counts AS (
            SELECT season, COUNT(DISTINCT game_id)*2.0/COUNT(DISTINCT team_id) AS team_games
            FROM player_game_stats WHERE season IN {SEASONS_SQL} GROUP BY season
        ), totals AS (
            SELECT p.season, p.player_id, p.position, COUNT(DISTINCT p.game_id) gp,
                SUM(p.goals) goals, SUM(p.assists) assists, SUM(p.points) points, SUM(p.sog) shots,
                SUM(p.hits) hits, SUM(p.pim) pim, CEIL(40.0*g.team_games/82.0) min_gp
            FROM player_game_stats p JOIN season_game_counts g USING (season)
            WHERE p.season IN {SEASONS_SQL} AND p.position NOT IN ('G')
            GROUP BY p.season,p.player_id,p.position,g.team_games
            HAVING COUNT(DISTINCT p.game_id) >= CEIL(40.0*g.team_games/82.0)
        ) SELECT season,player_id,position,gp,goals*84.0/gp goals84,assists*84.0/gp assists84,
            points*84.0/gp points84,shots*84.0/gp shots84,hits*84.0/gp hits84,pim*84.0/gp pim84,shots,goals
          FROM totals
    """).fetchall()

    def ranks(position_test: str, metric_index: int, labels=(1, 5, 10, 25, 50)) -> dict:
        by_season = defaultdict(list)
        for row in qualified:
            if position_test == "F" and row[2] == "D": continue
            if position_test == "D" and row[2] != "D": continue
            by_season[row[0]].append(row[metric_index])
        values = {str(rank): [] for rank in labels}
        per_season = []
        for season, sample in sorted(by_season.items()):
            sample.sort(reverse=True)
            row = {"season": season}
            for rank in labels:
                value = sample[rank-1] if len(sample) >= rank else None
                if value is not None: values[str(rank)].append(value)
                row[str(rank)] = round(value, 2) if value is not None else None
            per_season.append(row)
        return {"rank_targets": {str(rank): {"central": round(sum(values[str(rank)])/len(values[str(rank)]), 2)
                    if values[str(rank)] else None, "n_seasons": len(values[str(rank)])} for rank in labels},
                "per_season": per_season}

    forward_goals = ranks("F", 4)
    forward_assists = ranks("F", 5)
    forward_shots = ranks("F", 7, (1, 10, 50))
    hit_targets = ranks("ALL", 8, (1, 10, 50))
    pim_targets = ranks("ALL", 9, (1, 10, 50))

    shooting = con.execute(f"""
        WITH players AS (
            SELECT season,player_id,SUM(goals) goals,SUM(sog) shots
            FROM player_game_stats WHERE season IN {SEASONS_SQL} AND position NOT IN ('D','G')
            GROUP BY season,player_id HAVING SUM(sog)>=150
        ) SELECT season,MAX(goals*1.0/shots),QUANTILE_CONT(goals*1.0/shots,0.9),
            MEDIAN(goals*1.0/shots),COUNT(*) FROM players GROUP BY season ORDER BY season
    """).fetchall()
    shooting_targets = {}
    for label, index in (("maximum",1),("p90",2),("median",3)):
        season_values = [r[index] for r in shooting if r[index] is not None]
        shooting_targets[label] = {"central": round(sum(season_values)/len(season_values),5) if season_values else None,
            "n_seasons": len(season_values)}
    shooting_targets["minimum_shots"] = 150
    shooting_targets["per_season"] = [{"season":r[0],"maximum":round(r[1],5),"p90":round(r[2],5),
        "median":round(r[3],5),"players":r[4]} for r in shooting]

    positional = con.execute(f"""
        SELECT CASE WHEN position='D' THEN 'D' ELSE 'F' END,
            SUM(assists),SUM(goals) FROM player_game_stats
        WHERE season IN {SEASONS_SQL} AND position NOT IN ('G') GROUP BY 1
    """).fetchall()
    assists_per_goal = {position: {"central": round(assists/goals,5) if goals else None,
        "n": goals, "assists": assists,"goals":goals} for position,assists,goals in positional}

    fifty_goal_rows = con.execute(f"""
        SELECT season,COUNT(*) FROM (
            SELECT season,player_id,SUM(goals) goals FROM player_game_stats
            WHERE season IN {SEASONS_SQL} AND position NOT IN ('D','G')
            GROUP BY season,player_id HAVING SUM(goals)>=50
        ) GROUP BY season ORDER BY season
    """).fetchall()
    fifty_counts = [r[1] for r in fifty_goal_rows]

    home_rows = con.execute(f"""
        SELECT COUNT(DISTINCT CASE WHEN g.home_score>g.away_score THEN g.game_id END),COUNT(DISTINCT g.game_id),
            SUM(CASE WHEN e.event_owner_team_id=g.home_team_id AND e.type_desc_key IN ('shot-on-goal','goal') THEN 1 ELSE 0 END),
            SUM(CASE WHEN e.event_owner_team_id=g.away_team_id AND e.type_desc_key IN ('shot-on-goal','goal') THEN 1 ELSE 0 END),
            SUM(CASE WHEN e.event_owner_team_id=g.home_team_id AND e.type_desc_key='goal' AND e.period_type!='SO' THEN 1 ELSE 0 END),
            SUM(CASE WHEN e.event_owner_team_id=g.away_team_id AND e.type_desc_key='goal' AND e.period_type!='SO' THEN 1 ELSE 0 END)
        FROM games g LEFT JOIN events e ON e.game_id=g.game_id
        WHERE g.game_type=2 AND g.season IN {HOME_ICE_SQL}
    """).fetchone()
    home_wins,games,home_shots,away_shots,home_goals,away_goals = [v or 0 for v in home_rows]
    home_ice = {
        "home_win_percentage": {"central": round(home_wins/games,5) if games else None,"n":games},
        "home_shot_share": {"central": round(home_shots/(home_shots+away_shots),5) if home_shots+away_shots else None,
            "n":home_shots+away_shots},
        "home_goal_share": {"central": round(home_goals/(home_goals+away_goals),5) if home_goals+away_goals else None,
            "n":home_goals+away_goals},
        "seasons": config.HOME_ICE_SEASONS,
    }
    return {
        "forward_goals_by_rank": forward_goals,
        "forward_assists_by_rank": forward_assists,
        "forward_shots_by_rank": forward_shots,
        "forward_shooting_percentage_150_plus_shots": shooting_targets,
        "fifty_goal_forwards_per_season": {"central": round(sum(fifty_counts)/len(fifty_counts),2) if fifty_counts else None,
            "n_seasons":len(fifty_counts),"per_season":[{"season":s,"count":n} for s,n in fifty_goal_rows]},
        "assists_per_goal_by_position": assists_per_goal,
        "hits_by_rank": hit_targets,
        "penalty_minutes_by_rank": pim_targets,
        "fights_per_game": penalty_data["fights_per_game_league_wide"].get("all"),
        "home_ice": home_ice,
    }


def skater_position_targets(con) -> dict:
    """Position and star-production targets from the same regular seasons as D2c."""
    d_rows = con.execute(f"""
        WITH season_totals AS (
            SELECT season,
                SUM(CASE WHEN position='D' THEN goals ELSE 0 END) AS d_goals,
                SUM(goals) AS goals,
                SUM(CASE WHEN position='D' THEN sog ELSE 0 END) AS d_sog,
                SUM(CASE WHEN position='D' THEN 1 ELSE 0 END) AS d_player_games
            FROM player_game_stats WHERE season IN {SEASONS_SQL}
            GROUP BY season
        ), player_totals AS (
            SELECT season, player_id, position, SUM(goals) AS goals, SUM(points) AS points
            FROM player_game_stats WHERE season IN {SEASONS_SQL}
            GROUP BY season, player_id, position
        ), leaders AS (
            SELECT season,
                MAX(CASE WHEN position='D' THEN goals END) AS top_d_goals,
                MAX(CASE WHEN position='D' THEN points END) AS top_d_points
            FROM player_totals GROUP BY season
        )
        SELECT s.season, s.d_goals, s.goals, s.d_sog, s.d_player_games,
            l.top_d_goals, l.top_d_points
        FROM season_totals s JOIN leaders l USING (season) ORDER BY s.season
    """).fetchall()
    by_season = [{"season": r[0], "defensemen_goals": int(r[1] or 0), "all_goals": int(r[2] or 0),
        "defensemen_sog": int(r[3] or 0), "defensemen_player_games": int(r[4] or 0),
        "top_defenseman_goals": int(r[5] or 0), "top_defenseman_points": int(r[6] or 0)} for r in d_rows]
    denom = sum(r[2] for r in d_rows)
    d_goals = sum(r[1] for r in d_rows)
    d_sog = sum(r[3] for r in d_rows)
    top_d_points_rows = [r for r in d_rows if r[0] != "2020-21"]
    p60_rows = con.execute(f"""
        WITH shift_toi_game AS (
            SELECT season, game_id, player_id, SUM(toi_sec) AS toi FROM (
                SELECT season, game_id, player_id,
                    CAST(split_part(duration, ':', 1) AS INT)*60 + CAST(split_part(duration, ':', 2) AS INT) AS toi_sec
                FROM regular_shifts_dedup WHERE season IN {SEASONS_SQL}
            ) GROUP BY season, game_id, player_id
        ), player_seasons AS (
            SELECT p.season,p.player_id,SUM(p.points) AS points,SUM(t.toi) AS toi,
                SUM(p.points)*3600.0/NULLIF(SUM(t.toi),0) AS p60
            FROM player_game_stats p JOIN shift_toi_game t ON p.game_id=t.game_id AND p.player_id=t.player_id
            WHERE p.season IN {SEASONS_SQL}
            GROUP BY p.season,p.player_id
            HAVING SUM(t.toi) >= 800 * 60
        ), ranked AS (
            SELECT *, ROW_NUMBER() OVER (PARTITION BY season ORDER BY p60 DESC,player_id) AS rank
            FROM player_seasons
        )
        SELECT season, MAX(CASE WHEN rank=1 THEN p60 END) AS top1,
            AVG(CASE WHEN rank<=5 THEN p60 END) AS top5_mean
        FROM ranked GROUP BY season ORDER BY season
    """).fetchall()
    return {
        "d_share_of_attempts": d_vs_f_share(con),
        "d_shooting_percentage": {"central": round(d_goals / d_sog, 5) if d_sog else None, "n": d_sog},
        "d_share_of_goals": {"central": round(d_goals / denom, 5) if denom else None, "n": denom},
        "top_defenseman_goals": {"central": round(sum(r[5] for r in d_rows)/len(d_rows), 2) if d_rows else None,
            "n": len(d_rows), "per_season": [{"season":r[0],"value":r[5]} for r in d_rows]},
        "top_defenseman_points": {
            "central": round(sum(r[6] for r in top_d_points_rows)/len(top_d_points_rows), 2) if top_d_points_rows else None,
            "n": len(top_d_points_rows), "per_season": [{"season":r[0],"value":r[6]} for r in d_rows]},
        "defensemen_goal_totals_by_season": by_season,
        "points_per_60_all_situations": {
            "top1": {"central": round(sum(r[1] for r in p60_rows)/len(p60_rows), 3) if p60_rows else None,
                "n":len(p60_rows), "per_season":[{"season":r[0],"value":round(r[1],3)} for r in p60_rows]},
            "top5_mean": {"central": round(sum(r[2] for r in p60_rows)/len(p60_rows), 3) if p60_rows else None,
                "n":len(p60_rows), "per_season":[{"season":r[0],"value":round(r[2],3)} for r in p60_rows]},
        },
    }


# ---------------------------------------------------------------------------
# 8. Empty net, 6v5, EN goal rate; OT/SO frequency, SO success, 3v3 rate; home win%
# ---------------------------------------------------------------------------

def empty_net(con) -> dict:
    six_v_five = con.execute("""
        SELECT season, state, COUNT(*) AS n
        FROM team_ev_state
        WHERE own_skaters = 6 AND opp_skaters = 5 AND opp_goalie_in = 1
          AND type_desc_key IN ('shot-on-goal', 'missed-shot', 'blocked-shot', 'goal')
        GROUP BY 1, 2
    """).fetchall()
    toi_6v5 = con.execute("""
        SELECT season, SUM(dt) AS toi FROM toi_rows
        WHERE own_skaters = 6 AND opp_skaters = 5 AND opp_goalie_in = 1 GROUP BY 1
    """).fetchall()
    toi_map = dict(toi_6v5)
    six_v_five_rate = agg([(s, n, toi_map.get(s, 0)) for s, _st, n in six_v_five], scale=3600.0, min_den=600)

    en_goal = con.execute("""
        SELECT season,
            SUM(CASE WHEN type_desc_key = 'goal' THEN 1 ELSE 0 END) AS goals,
            SUM(CASE WHEN type_desc_key IN ('shot-on-goal', 'missed-shot', 'blocked-shot', 'goal') THEN 1 ELSE 0 END) AS attempts
        FROM team_ev_state WHERE state = 'empty_net' GROUP BY 1
    """).fetchall()
    en_goal_rate = agg([(s, g, a) for s, g, a in en_goal], min_den=20)
    game_counts = dict(con.execute(f"SELECT season, COUNT(*) FROM games WHERE game_type=2 AND season IN {SEASONS_SQL} GROUP BY 1").fetchall())
    en_by_season = {s: g for s, g, _ in en_goal}
    en_goals_per_game = agg([(s, en_by_season.get(s, 0), game_counts[s]) for s in game_counts], min_den=1)

    # data-based cross-check (replaces a memorized "official season total"
    # reference): count EN goals a second, independent way from MoneyPuck's own
    # awayEmptyNet/homeEmptyNet flags, and compare to the NHL-pbp-derived count
    # above. Two independently-sourced counts landing close together is a much
    # stronger sanity check than comparing to a number I'm not sure I recall right.
    # must check the SHOOTER's *opponent's* net specifically -- (awayEmptyNet=1 OR
    # homeEmptyNet=1) alone also matches the pulled-goalie team's own shots at the
    # opponent's still-defended net (a 6v5 goal, not an empty-net goal), which
    # inflated this count by exactly the systematic gap the cross-check caught below.
    en_goals_nhl_pbp = dict((s, g) for s, g, _a in en_goal)
    en_goals_mp_rows = con.execute(f"""
        SELECT season, SUM(goal) AS en_goals
        FROM moneypuck_shots
        WHERE isPlayoffGame = 0 AND season IN {SEASONS_SQL}
          AND ((isHomeTeam = 1 AND awayEmptyNet = 1) OR (isHomeTeam = 0 AND homeEmptyNet = 1))
        GROUP BY 1
    """).fetchall()
    en_goals_cross_check = {}
    for season, mp_goals in en_goals_mp_rows:
        pbp_goals = en_goals_nhl_pbp.get(season)
        en_goals_cross_check[season] = {
            "nhl_pbp": pbp_goals,
            "moneypuck": mp_goals,
            "ratio": round(pbp_goals / mp_goals, 4) if pbp_goals and mp_goals else None,
        }

    pull_rows = con.execute("""
        WITH pulled AS (
            SELECT season, game_id, team_id, period,
                own_score, opp_score,
                ROW_NUMBER() OVER (PARTITION BY season, game_id, team_id ORDER BY period DESC) AS rn
            FROM toi_rows
            WHERE own_goalie_in = 0 AND opp_goalie_in = 1 AND own_skaters = 6 AND period = 3
        )
        SELECT season, (opp_score - own_score) AS deficit, COUNT(*) AS n
        FROM pulled WHERE rn = 1 GROUP BY 1, 2
    """).fetchall()
    deficit_buckets = defaultdict(lambda: defaultdict(int))
    for season, deficit, n in pull_rows:
        if deficit is None:
            continue
        bucket = str(deficit) if deficit <= 2 else "3+"
        deficit_buckets[season][bucket] += n
    pull_by_deficit_count = {}
    for season, buckets in deficit_buckets.items():
        pull_by_deficit_count[season] = dict(buckets)

    return {
        "six_v_five_attempts_per_60": six_v_five_rate,
        "en_goal_rate_per_attempt": en_goal_rate,
        "en_goals_per_game": en_goals_per_game,
        "en_goals_cross_check_nhl_pbp_vs_moneypuck": en_goals_cross_check,
        "pulls_in_3rd_by_deficit_count_per_season": pull_by_deficit_count,
    }


def ot_so_home(con) -> dict:
    counts = con.execute(f"""
        SELECT season, last_period_type, COUNT(*) AS n,
            SUM(COUNT(*)) OVER (PARTITION BY season) AS total
        FROM games WHERE game_type = 2 AND season IN {SEASONS_SQL}
        GROUP BY 1, 2
    """).fetchall()
    ot_so_rate = agg([(s, lpt, n, tot) for s, lpt, n, tot in counts], min_den=20)

    so_attempts = con.execute("""
        SELECT g.season, SUM(CASE WHEN e.type_desc_key = 'goal' THEN 1 ELSE 0 END) AS goals,
            COUNT(*) AS attempts
        FROM events e JOIN games g ON g.game_id = e.game_id
        WHERE g.game_type = 2 AND e.period_type = 'SO'
          AND e.type_desc_key IN ('goal', 'shot-on-goal', 'missed-shot', 'failed-shot-attempt')
        GROUP BY 1
    """).fetchall()
    so_success = agg([(s, g, a) for s, g, a in so_attempts], min_den=20)

    home = con.execute(f"""
        SELECT season, SUM(CASE WHEN home_score > away_score THEN 1 ELSE 0 END) AS wins, COUNT(*) AS total
        FROM games WHERE game_type = 2 AND season IN {HOME_ICE_SQL} GROUP BY 1
    """).fetchall()
    home_win_pct = agg([(s, w, t) for s, w, t in home], min_den=20)

    return {"ot_so_frequency": ot_so_rate, "shootout_success_rate": so_success, "home_win_pct": home_win_pct}


def back_to_back(con) -> dict:
    """Within-goalie comparison: for each goalie, GSAx/60 (MoneyPuck xGoals minus
    goals allowed, all situations) on the second night of a back-to-back vs. on
    rested nights, then the back-to-back *minus* rested difference is taken
    per-goalie before averaging -- this controls for the selection effect a
    pooled (between-goalie) comparison can't (teams tend to start their better/
    more-trusted goalie on the tired night, which would flatter "b2b" pooled with
    everyone else's rested games). Requires >=3 appearances of each kind for a
    goalie to be included, so one noisy start can't dominate."""
    # NOTE: moneypuck_gamelevel_goalies.gameId is the FULL NHL game_id (no
    # transform needed) -- unlike moneypuck_shots.game_id, which is the short
    # form (NHL game_id % 1_000_000, verified separately). Different MoneyPuck
    # CSVs use different id conventions; don't assume one applies to the other.
    con.execute(f"""
        CREATE TEMP VIEW goalie_games_mp AS
        SELECT gg.season, g.game_date, gg.team_id, gg.player_id,
            m.xGoals, m.goals AS mp_goals, m.icetime
        FROM goalie_game_stats gg
        JOIN games g ON g.game_id = gg.game_id
        JOIN moneypuck_gamelevel_goalies m
            ON m.gameId = g.game_id AND m.season = g.season
           AND m.playerId = gg.player_id AND m.situation = 'all'
        WHERE g.game_type = 2 AND g.season IN {SEASONS_SQL}
          AND gg.shots_against > 0 AND m.icetime > 0
    """)

    rows = con.execute("""
        SELECT a.season, a.player_id,
            CASE WHEN b.player_id IS NOT NULL THEN 'b2b' ELSE 'rested' END AS grp,
            SUM(a.xGoals - a.mp_goals) AS gsax, SUM(a.icetime) AS toi, COUNT(*) AS n
        FROM goalie_games_mp a
        LEFT JOIN goalie_games_mp b
          ON b.team_id = a.team_id AND b.player_id = a.player_id
         AND CAST(b.game_date AS DATE) = CAST(a.game_date AS DATE) - INTERVAL 1 DAY
        GROUP BY 1, 2, 3
    """).fetchall()

    by_player_season = defaultdict(dict)
    for season, player_id, grp, gsax, toi, n in rows:
        by_player_season[(season, player_id)][grp] = (gsax, toi, n)

    MIN_APPEARANCES = 3
    diff_rows = []  # (season, diff_gsax60, weight) for agg()
    n_b2b_appearances = 0
    n_rested_appearances = 0
    n_goalies_qualifying = set()
    for (season, player_id), grp_data in by_player_season.items():
        if "b2b" not in grp_data or "rested" not in grp_data:
            continue
        b2b_gsax, b2b_toi, b2b_n = grp_data["b2b"]
        rest_gsax, rest_toi, rest_n = grp_data["rested"]
        if b2b_n < MIN_APPEARANCES or rest_n < MIN_APPEARANCES:
            continue
        b2b_60 = b2b_gsax / b2b_toi * 3600
        rest_60 = rest_gsax / rest_toi * 3600
        diff_rows.append((season, (b2b_60 - rest_60) * b2b_toi, b2b_toi))
        n_b2b_appearances += b2b_n
        n_rested_appearances += rest_n
        n_goalies_qualifying.add(player_id)

    diff_agg = agg(diff_rows, min_den=1.0)
    return {
        "gsax60_diff_b2b_minus_rested": diff_agg,
        "n_goalies_qualifying": len(n_goalies_qualifying),
        "n_b2b_appearances": n_b2b_appearances,
        "n_rested_appearances": n_rested_appearances,
        "min_appearances_per_side": MIN_APPEARANCES,
    }


# ---------------------------------------------------------------------------
# Assemble + report
# ---------------------------------------------------------------------------

REFERENCES = {
    "goals_per_team_per_game": "modern NHL ~3.0-3.2",
    "shots_on_goal_per_team_per_game": "modern NHL ~29-31",
    "pp_pct": "modern NHL ~20-21%",
    "faceoff_pct_spread": "centers typically 40-60%, league mean 50%",
    "home_win_pct": "modern NHL ~53-55%",
    "shootout_success_rate": "modern NHL ~33%",
    "sv_pct": "modern NHL ~0.900-0.905",
    "blocked_share_5v5": "roughly 12-15% of 5v5 attempts",
    "missed_share_5v5": "roughly 22-25% of 5v5 attempts",
}


def compute_all() -> dict:
    def timed(label, action, *args):
        started = perf_counter()
        value = action(*args)
        print(f"[fits] {label}: {perf_counter() - started:.2f}s", flush=True)
        return value

    con = timed("open inputs and cache regular shifts", open_con)
    timed("build game-state views", build_state_views, con)
    penalty_data = timed("penalties and PP", penalties, con)
    empty_net_data = timed("empty-net", empty_net, con)
    ot_data = timed("OT/SO and home ice", ot_so_home, con)
    danger_data = timed("danger tiers", danger_tiers, con)
    shift_data = timed("shift lengths", shift_lengths, con)
    out = {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "seasons": SEASONS,
        "home_ice_seasons": config.HOME_ICE_SEASONS,
        "scope": "regular season only (game_type=2); playoffs and 2026-27 excluded",
        "shot_attempts_per_60": timed("attempt rates", attempts_per_60, con),
        "block_miss_share": timed("blocked/missed shares", block_miss_share, con),
        "d_share_of_attempts": timed("D attempt share", d_vs_f_share, con),
        "danger_tiers": danger_data,
        "assists": timed("assists and assists per goal", assists, con),
        "shift_lengths": shift_data,
        "toi_share_by_rank": timed("TOI share by unit rank", toi_share_by_rank, con),
        "faceoffs": timed("faceoffs", faceoffs, con),
        "penalties": penalty_data,
        "other_events_per_60": timed("other events", other_events, con),
        "empty_net": empty_net_data,
        "ot_so_home": ot_data,
        "goalie_back_to_back": timed("goalie back-to-back", back_to_back, con),
        "calibration_targets": timed("calibration targets", calibration_targets, con, penalty_data, ot_data,
            empty_net_data, danger_data, shift_data),
    }
    con.close()
    return out


def write_json(data: dict) -> None:
    config.DEFAULT_PARAMS_OUT.parent.mkdir(parents=True, exist_ok=True)
    with open(config.DEFAULT_PARAMS_OUT, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, default=str)


def _fmt(entry) -> str:
    if not entry or entry.get("central") is None:
        return "n/a"
    c = entry["central"]
    rng = entry.get("range")
    rng_s = f" (range {rng[0]:.3g}-{rng[1]:.3g})" if rng else ""
    return f"{c:.4g}{rng_s}"


def write_report(data: dict) -> None:
    lines = [
        "# D2c base rates report",
        "",
        f"Generated {data['generated_at']}. Seasons: {', '.join(data['seasons'])} (regular season only).",
        "Every value is **central (pooled across seasons)** with a **range** = min-max of the",
        "per-season value, per 11's calibration philosophy. `n/a` means too little data in-sample",
        "to trust a value (see min-sample thresholds in `base_rates.py`).",
        "",
        "## Shot attempts per 60, by game state (score states pooled for readability; full detail in JSON)",
        "",
        "| State | Attempts/60 | NHL reference |",
        "|---|---|---|",
    ]
    state_totals = defaultdict(lambda: [0.0, 0.0, []])
    for key, entry in data["shot_attempts_per_60"].items():
        state = key.split("/")[0]
        if entry["central"] is not None:
            state_totals[state][0] += entry["n"] * entry["central"] / 3600 if entry["n"] else 0
    # simpler: just show 5v5/tied as the headline row, and dump the rest as a note
    tied_5v5 = data["shot_attempts_per_60"].get("5v5/tied", {})
    lines.append(f"| 5v5 (tied) | {_fmt(tied_5v5)} | this is Corsi (unblocked+blocked attempts); public 5v5 Corsi-for/60 sits ~55-62 |")
    for key in sorted(data["shot_attempts_per_60"]):
        if key == "5v5/tied":
            continue
        lines.append(f"| {key} | {_fmt(data['shot_attempts_per_60'][key])} | - |")
    lines += [
        "",
        "## Block / missed share of attempts, by state",
        "",
        "| State | Blocked share | Missed share |",
        "|---|---|---|",
    ]
    states = sorted(set(data["block_miss_share"]["blocked_share"]) | set(data["block_miss_share"]["missed_share"]))
    for state in states:
        b = _fmt(data["block_miss_share"]["blocked_share"].get(state))
        m = _fmt(data["block_miss_share"]["missed_share"].get(state))
        lines.append(f"| {state} | {b} | {m} |")
    lines.append(f"\n_Reference: 5v5 blocked share {REFERENCES['blocked_share_5v5']}, missed share {REFERENCES['missed_share_5v5']}._")

    lines += [
        "",
        "## D share of shot attempts",
        "",
        f"- D: {_fmt(data['d_share_of_attempts'].get('all', list(data['d_share_of_attempts'].values())[0] if data['d_share_of_attempts'] else None))}",
        "  (reference: D typically ~35-38% of team shot attempts)",
        "",
        "## Danger tiers (5, binned on MoneyPuck xG quintiles)",
        "",
        f"Tier edges (xG): very_low < {data['danger_tiers']['tier_edges_xg']['very_low_lt']:.4f} <= low < "
        f"{data['danger_tiers']['tier_edges_xg']['low_lt']:.4f} <= medium < "
        f"{data['danger_tiers']['tier_edges_xg']['medium_lt']:.4f} <= high < "
        f"{data['danger_tiers']['tier_edges_xg']['high_lt']:.4f} <= very_high",
        "",
        "**Definition:** rebound rate after a save = count of saves (on-net, non-goal unblocked shots)",
        "where MoneyPuck's own `shotGeneratedRebound` flag is set on that same shot, divided by the count",
        "of saves -- numerator and denominator are the same `shotWasOnGoal=1 AND goal=0` population, so",
        "the two can't drift out of definitional sync with each other.",
        "",
        f"- {_fmt(data['danger_tiers']['rebound_rate_after_save'].get('all', list(data['danger_tiers']['rebound_rate_after_save'].values())[0] if data['danger_tiers']['rebound_rate_after_save'] else None))}"
        "  (no independent cross-check source for this one -- `shotGeneratedRebound` is MoneyPuck's own",
        " model output, not something we can verify against a second data source the way the EN-goal",
        " count below is; take it as MoneyPuck's definition of a rebound, not a universal one)",
        "",
        "Full share-per-tier and goal-rate-per-tier/type/state cross-tabs are in the JSON",
        "(`danger_tiers.share_per_tier`, `danger_tiers.goal_rate_per_tier`) -- too large for this table.",
        "",
        "## Assists",
        "",
        f"- Assisted-goal share: {_fmt(data['assists']['assisted_goal_share'].get('all', list(data['assists']['assisted_goal_share'].values())[0] if data['assists']['assisted_goal_share'] else None))}",
        f"- D share of primary assists: {_fmt(data['assists']['d_share_of_primary_assists'].get('all', list(data['assists']['d_share_of_primary_assists'].values())[0] if data['assists']['d_share_of_primary_assists'] else None))}",
        f"- D share of secondary assists: {_fmt(data['assists']['d_share_of_secondary_assists'].get('all', list(data['assists']['d_share_of_secondary_assists'].values())[0] if data['assists']['d_share_of_secondary_assists'] else None))}",
        f"- Primary share of all assists: {_fmt(data['assists']['primary_share_of_assists'].get('all', list(data['assists']['primary_share_of_assists'].values())[0] if data['assists']['primary_share_of_assists'] else None))} (reference: ~55-58%, since every goal has at most one A1 but can have 0 or 1 A2)",
        f"- **Data-based cross-check** -- total assists handed out per goal: {_fmt(data['assists']['assists_per_goal'].get('all', list(data['assists']['assists_per_goal'].values())[0] if data['assists']['assists_per_goal'] else None))} (expected ~1.6-1.7; this is total A1+A2 counts over goal count, independent of the assisted-goal-share figure above)",
        "",
        "## Shift lengths (real shifts, type_code=517 only -- excludes the known 505 marker rows)",
        "",
        "| Group | Mean (s) | p25/p50/p75 (s) |",
        "|---|---|---|",
    ]
    for grp in ("F", "D"):
        mean_entry = data["shift_lengths"]["mean_shift_seconds"].get(grp)
        pct = data["shift_lengths"]["percentiles_seconds_p25_p50_p75"].get(grp)
        pct_s = f"{pct[0]:.0f}/{pct[1]:.0f}/{pct[2]:.0f}" if pct else "n/a"
        lines.append(f"| {grp} | {_fmt(mean_entry)} | {pct_s} |")
    lines.append("\n_Reference: F shifts ~45s, D shifts ~48-52s (D shifts run slightly longer)._")

    lines += [
        "",
        "## TOI share by line/pair rank, split by state (5v5 / PP / PK)",
        "",
        "5v5 (lines/pairs, share of each position group's 5v5 TOI -- shift matched to the state active",
        "at the shift's start, a per-shift approximation; see Limitations):",
        "",
        "| Group | Rank | Share |",
        "|---|---|---|",
    ]
    for key in sorted(data["toi_share_by_rank"]["5v5"]):
        grp, rank = key.split("/")
        lines.append(f"| {grp} | {rank} | {_fmt(data['toi_share_by_rank']['5v5'][key])} |")
    lines += [
        "",
        "Special teams (PP1/PP2, PK1/PK2 -- all skaters ranked together per unit, share of team PP/PK TOI,",
        "exact interval overlap, not the shift-start approximation used for 5v5 above):",
        "",
        "| Unit | Share |",
        "|---|---|",
    ]
    for key in sorted(data["toi_share_by_rank"]["special_teams"]):
        lines.append(f"| {key} | {_fmt(data['toi_share_by_rank']['special_teams'][key])} |")
    lines += [
        "",
        "_PP1/PP2 and PK1/PK2 are ranked **within each game**, not a season-long \"who's on the depth",
        "chart's top unit\" label -- verified against raw per-game overlap (e.g. one spot-checked game:",
        "238s of real team PP time, shift overlaps summed to exactly 238*5=1190 player-seconds, confirming",
        "the overlap math itself is exact). What drags PP1's *share* down to ~12% is that within a single",
        "game, PP time is often split across 8-11 different players (multiple separate penalties, bench",
        "personnel taking the first few seconds before the regular unit comes on, etc.), not a clean 5-man",
        "top unit playing nearly the whole time -- so 'top 5 by TOI that game' isn't as dominant a slice",
        "of the pie as a season-aggregated PP1-unit stat would suggest. Take this as what it measures",
        "(per-game top-N-by-TOI share), not a proxy for 'how good is this team's natural PP1 unit.'_",
    ]

    lines += [
        "",
        "## Faceoffs",
        "",
        f"- Faceoffs per game (total, one event per draw): {_fmt(data['faceoffs']['faceoffs_per_game_total'].get('all', list(data['faceoffs']['faceoffs_per_game_total'].values())[0] if data['faceoffs']['faceoffs_per_game_total'] else None))} (reference: ~60-64 total/game, i.e. ~30-32/team)",
        "- Zone mix (O/D/N): see JSON `faceoffs.zone_mix` (reference: roughly even, slight O-zone tilt for home team draws)",
        "",
        "## Penalties, fights, PP opportunities",
        "",
        f"- PP opportunities per team per game: {_fmt(data['penalties']['pp_opportunities_per_team_per_game'].get('all', list(data['penalties']['pp_opportunities_per_team_per_game'].values())[0] if data['penalties']['pp_opportunities_per_team_per_game'] else None))} (reference: ~3.0-3.5/team/game; {REFERENCES['pp_pct']})",
        f"- PP conversion (PP goals / net PP opportunities): {_fmt(data['penalties']['pp_conversion_rate'].get('all', list(data['penalties']['pp_conversion_rate'].values())[0] if data['penalties']['pp_conversion_rate'] else None))}",
        f"- Fights per game (league-wide): {_fmt(data['penalties']['fights_per_game_league_wide'].get('all', list(data['penalties']['fights_per_game_league_wide'].values())[0] if data['penalties']['fights_per_game_league_wide'] else None))} (reference: modern NHL well under 1 fight per 3 games)",
        "- Penalty type mix and per-60-by-state: see JSON `penalties.penalty_type_mix`, `penalties.penalties_per_60_by_state`",
        "  (PP opportunities above are netted of coincidental/offsetting minors -- pairs of simultaneous",
        "  penalties on both teams cancel to 4v4 rather than counting as a PP for either side)",
        "",
        "## Other events, per 60 (all situations)",
        "",
        "| Event | Per 60 |",
        "|---|---|",
    ]
    for typ, entry in data["other_events_per_60"].items():
        val = list(entry.values())[0] if entry else None
        lines.append(f"| {typ} | {_fmt(val)} |")

    lines += [
        "",
        "## Empty net / 6v5 / OT / shootout / home ice",
        "",
        f"- 6v5 (pulled-goalie team) attempts/60: {_fmt(data['empty_net']['six_v_five_attempts_per_60'].get('all', list(data['empty_net']['six_v_five_attempts_per_60'].values())[0] if data['empty_net']['six_v_five_attempts_per_60'] else None))}",
        f"- EN goal rate per attempt at an empty net: {_fmt(data['empty_net']['en_goal_rate_per_attempt'].get('all', list(data['empty_net']['en_goal_rate_per_attempt'].values())[0] if data['empty_net']['en_goal_rate_per_attempt'] else None))}"
        " ('empty_net' here is broader than the popular desperation-pull stat -- it's any shot while",
        "  the opponent's goalie is out for any reason, including delayed-penalty extra-attacker pulls)",
        "- Pull timing by deficit: see JSON `empty_net.pulls_in_3rd_by_deficit_count_per_season` (counts per season per deficit bucket, 3rd period only)",
        "",
        "**Data-based cross-check** -- EN goals per season counted two independent ways (NHL pbp's",
        "goalie-in flags vs. MoneyPuck's own awayEmptyNet/homeEmptyNet flags on the same underlying games):",
        "",
        "| Season | NHL pbp | MoneyPuck | Ratio |",
        "|---|---|---|---|",
    ]
    for season in sorted(data["empty_net"]["en_goals_cross_check_nhl_pbp_vs_moneypuck"]):
        row = data["empty_net"]["en_goals_cross_check_nhl_pbp_vs_moneypuck"][season]
        lines.append(f"| {season} | {row['nhl_pbp']} | {row['moneypuck']} | {row['ratio']} |")
    lines += [
        "",
        f"- Home win %: {_fmt(data['ot_so_home']['home_win_pct'].get('all', list(data['ot_so_home']['home_win_pct'].values())[0] if data['ot_so_home']['home_win_pct'] else None))} (reference: {REFERENCES['home_win_pct']}; 2020-21 excluded, no fans)",
        f"- Shootout success rate per attempt: {_fmt(data['ot_so_home']['shootout_success_rate'].get('all', list(data['ot_so_home']['shootout_success_rate'].values())[0] if data['ot_so_home']['shootout_success_rate'] else None))} (reference: {REFERENCES['shootout_success_rate']})",
        "- OT/SO/REG frequency: see JSON `ot_so_home.ot_so_frequency`",
        "",
    ]
    b2b = data["goalie_back_to_back"]
    lines += [
        "## Goalie back-to-backs (within-goalie GSAx/60 comparison)",
        "",
        "Same goalie, back-to-back start vs. rested start, GSAx/60 = (MoneyPuck xGoals - goals",
        "allowed) per 60, all situations. Per-goalie b2b-minus-rested difference, averaged",
        f"(TOI-weighted) across goalies with >= {b2b['min_appearances_per_side']} appearances of each kind",
        "-- this is a paired/within-goalie design, not a pooled between-goalie one, so it isn't",
        "distorted by teams preferentially starting their better goalie on the tired night.",
        "",
        f"- GSAx/60, b2b minus rested: {_fmt(b2b['gsax60_diff_b2b_minus_rested'].get('all'))}",
        f"- Goalies qualifying: {b2b['n_goalies_qualifying']}",
        f"- Back-to-back appearances: {b2b['n_b2b_appearances']}; rested appearances: {b2b['n_rested_appearances']}",
        "",
        "_A negative value means a goalie allows more than their expected goals (by MoneyPuck's",
        "model) on the second night of a back-to-back relative to their own rested nights. If this",
        "comes out near zero, that's a real finding worth keeping as-is, not a bug to chase -- modern",
        "NHL teams manage goalie workload carefully, which would shrink exactly this effect._",
    ]

    lines += [
        "",
        "## Limitations / documented simplifications",
        "",
        "- **5v5 TOI-by-rank's state match is per-shift (by shift start), not exact sub-shift overlap.**",
        "  Shifts carry no situation code, so a shift that starts 5v5 and ends mid-penalty is counted",
        "  entirely as 5v5. Shifts are short (~45-50s) relative to how long 5v5 persists, so this should",
        "  be a small effect there. PP/PK use exact interval overlap instead (see the TOI-by-rank section",
        "  above), since special-teams states are short enough that the per-shift approximation produced",
        "  visibly wrong numbers (too many players credited with meaningful PP/PK time).",
        "- **Score state uses the running score *before* the event**, computed from cumulative goal",
        "  counts (not the NHL API's own home_score/away_score fields, which are only populated on",
        "  the goal event itself) -- confirmed by a test (`test_goal_event_uses_score_before_itself_not_after`).",
        "- **Any skater combination outside {5v5, 5v4, 4v5, 4v4, 3v3, 5v3, empty_net} is pooled into**",
        "  **`other`** (e.g. 4v3, 6v5 is broken out separately as its own metric, not folded into `other`).",
        "- **MoneyPuck shot files exclude blocked shots by design** (11's known gaps) -- danger tiers,",
        "  goal rates, and rebound rates are therefore over unblocked attempts only, consistent with 03b.",
    ]

    targets = data["calibration_targets"]
    lines += [
        "",
        "## E2 calibration targets (regular season, league game totals)",
        "",
        f"- Goals/game, both teams, regulation + OT, shootout winner excluded: {_fmt(targets['goals_per_game_both_teams_regulation_ot'])}",
        f"- Shots on goal/game, both teams: {_fmt(targets['shots_on_goal_per_game_both_teams'])}",
        f"- Shooting percentage: {_fmt(targets['shooting_percentage'])}",
        f"- Save percentage: {_fmt(targets['save_percentage'])}",
        f"- PP conversion: {_fmt(targets['pp_conversion_rate'])}; PK rate: {_fmt(targets['pk_rate'])}",
        f"- PP opportunities/team/game: {_fmt(targets['pp_opportunities_per_team_per_game'])}",
        f"- OT rate: {_fmt(targets['ot_rate'])}; shootout rate: {_fmt(targets['shootout_rate'])}",
        f"- Empty-net goals/game: {_fmt(targets['empty_net_goals_per_game'])}",
        f"- 3v3 OT goals per five minutes / OT scoring rate: {_fmt(targets['three_v_three_overtime']['goals_per_5_minutes'])} / {_fmt(targets['three_v_three_overtime']['scoring_rate_per_overtime'])}",
        f"- OT scoring rate is OTs decided before a shootout divided by all games reaching OT: {_fmt(targets['three_v_three_overtime']['scoring_rate_per_overtime'])}",
        f"- 84-game point concentration and 100-point player counts by season: see JSON `calibration_targets.production_concentration` ({targets['production_concentration']['n_seasons']} seasons).",
        f"- League-wide assists per goal: {_fmt(data['assists']['assists_per_goal'].get('all', list(data['assists']['assists_per_goal'].values())[0] if data['assists']['assists_per_goal'] else None))}",
        f"- D share of attempts / goals: {_fmt(targets['position_and_star_targets']['d_share_of_attempts'].get('all'))} / {_fmt(targets['position_and_star_targets']['d_share_of_goals'])}",
        f"- D shooting percentage: {_fmt(targets['position_and_star_targets']['d_shooting_percentage'])}",
        f"- Top-D goals / points by season and top-1/top-5 points per 60: see JSON `calibration_targets.position_and_star_targets`.",
        "- Top-D points central mean excludes 2020-21; listed per-season values are raw regular-season totals.",
        "- P/60 leaders include only player-seasons with at least 800 regular-season all-situations minutes.",
        "- Per-team-game spread (mean, SD, p05, p95): see JSON `calibration_targets.team_game_spread`.",
        f"- Mean shift seconds F/D: {_fmt(data['shift_lengths']['mean_shift_seconds'].get('F'))} / {_fmt(data['shift_lengths']['mean_shift_seconds'].get('D'))}",
        "- Danger-tier shares and average F/D/top-pair D TOI seconds: see JSON `calibration_targets`.",
    ]

    config.DEFAULT_REPORT_OUT.parent.mkdir(parents=True, exist_ok=True)
    config.DEFAULT_REPORT_OUT.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")


def main() -> None:
    data = compute_all()
    write_json(data)
    write_report(data)
    print(f"Wrote {config.DEFAULT_PARAMS_OUT}")
    print(f"Wrote {config.DEFAULT_REPORT_OUT}")


if __name__ == "__main__":
    main()
