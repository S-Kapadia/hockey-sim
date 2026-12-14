"""D2b: validation report over the views created by db.py. Read-only --
reports discrepancies, never fixes them.
"""
from __future__ import annotations

import duckdb

# (table, key columns) -- duplicate check looks for >1 row sharing these keys.
DUPLICATE_KEYS = [
    ("games", ["game_id"]),
    ("events", ["game_id", "event_id"]),
    ("shifts", ["game_id", "player_id", "period", "shift_number"]),
    ("player_game_stats", ["game_id", "player_id"]),
    ("goalie_game_stats", ["game_id", "player_id"]),
    ("players", ["player_id"]),
    ("rosters", ["season", "team", "player_id"]),
    ("draft_picks", ["draft_year", "overall_pick"]),
    ("award_votes", ["award", "season_award_year", "player"]),
]

# (table, player-id column) for orphan checks against players.player_id.
PLAYER_ID_REFS = [
    ("rosters", "player_id"),
    ("player_game_stats", "player_id"),
    ("goalie_game_stats", "player_id"),
    ("shifts", "player_id"),
    ("events", "scoring_player_id"),
    ("events", "shooting_player_id"),
    ("events", "assist1_player_id"),
    ("events", "assist2_player_id"),
    ("draft_picks", "player_id"),
]


def _existing_tables(con: duckdb.DuckDBPyConnection) -> set[str]:
    return {r[0] for r in con.execute("SHOW TABLES").fetchall()}


def row_counts(con: duckdb.DuckDBPyConnection) -> dict[str, int]:
    tables = sorted(_existing_tables(con))
    return {t: con.execute(f"SELECT count(*) FROM {t}").fetchone()[0] for t in tables}


def game_counts_per_season(con: duckdb.DuckDBPyConnection) -> list[dict]:
    if "games" not in _existing_tables(con):
        return []
    rows = con.execute(
        "SELECT season, "
        "count(*) FILTER (WHERE game_type = 2) AS regular, "
        "count(*) FILTER (WHERE game_type = 3) AS playoffs "
        "FROM games GROUP BY season ORDER BY season"
    ).fetchall()
    return [{"season": s, "regular": r, "playoffs": p} for s, r, p in rows]


def box_score_vs_pbp_goals(con: duckdb.DuckDBPyConnection) -> dict:
    tables = _existing_tables(con)
    if "games" not in tables or "events" not in tables:
        return {"checked": 0, "mismatches": []}
    rows = con.execute("""
        WITH pbp_goals AS (
            SELECT game_id, count(*) AS n FROM events WHERE type_desc_key = 'goal' GROUP BY game_id
        )
        SELECT g.season, g.game_id, g.last_period_type,
               g.home_score + g.away_score AS box_goals,
               COALESCE(pg.n, 0) AS pbp_goals
        FROM games g LEFT JOIN pbp_goals pg ON pg.game_id = g.game_id
    """).fetchall()
    mismatches = [
        {"season": s, "game_id": gid, "last_period_type": lpt, "box_goals": bg, "pbp_goals": pg}
        for s, gid, lpt, bg, pg in rows if bg != pg
    ]
    by_period = {}
    for m in mismatches:
        by_period[m["last_period_type"]] = by_period.get(m["last_period_type"], 0) + 1
    return {"checked": len(rows), "mismatches": mismatches, "mismatches_by_period_type": by_period}


def moneypuck_shots_vs_pbp_shots(con: duckdb.DuckDBPyConnection) -> list[dict]:
    tables = _existing_tables(con)
    if "moneypuck_shots" not in tables or "events" not in tables:
        return []
    rows = con.execute("""
        SELECT e.season,
               count(*) FILTER (WHERE e.type_desc_key IN ('shot-on-goal','missed-shot','goal')) AS pbp_unblocked,
               count(*) FILTER (WHERE e.type_desc_key = 'blocked-shot') AS pbp_blocked
        FROM events e GROUP BY e.season
    """).fetchall()
    pbp_by_season = {s: {"pbp_unblocked": u, "pbp_blocked": b} for s, u, b in rows}

    mp_rows = con.execute("SELECT season, count(*) AS mp_shots FROM moneypuck_shots GROUP BY season").fetchall()
    mp_by_season = {s: n for s, n in mp_rows}

    out = []
    for season in sorted(set(pbp_by_season) | set(mp_by_season)):
        pbp = pbp_by_season.get(season, {"pbp_unblocked": None, "pbp_blocked": None})
        out.append({
            "season": season,
            "moneypuck_shots": mp_by_season.get(season),
            "pbp_unblocked_attempts": pbp["pbp_unblocked"],
            "pbp_blocked_attempts": pbp["pbp_blocked"],
        })
    return out


def orphan_player_ids(con: duckdb.DuckDBPyConnection) -> list[dict]:
    tables = _existing_tables(con)
    if "players" not in tables:
        return [{"table": t, "column": c, "orphans": None, "note": "players table not built"}
                for t, c in PLAYER_ID_REFS if t in tables]
    out = []
    for table, column in PLAYER_ID_REFS:
        if table not in tables:
            continue
        n = con.execute(f"""
            SELECT count(*) FROM (
                SELECT DISTINCT {column} AS pid FROM {table} WHERE {column} IS NOT NULL
            ) t WHERE pid NOT IN (SELECT player_id FROM players)
        """).fetchone()[0]
        out.append({"table": table, "column": column, "orphans": n})
    return out


def duplicate_rows(con: duckdb.DuckDBPyConnection) -> list[dict]:
    tables = _existing_tables(con)
    out = []
    for table, keys in DUPLICATE_KEYS:
        if table not in tables:
            continue
        key_cols = ", ".join(keys)
        n = con.execute(f"""
            SELECT count(*) FROM (
                SELECT {key_cols} FROM {table} GROUP BY {key_cols} HAVING count(*) > 1
            )
        """).fetchone()[0]
        out.append({"table": table, "keys": keys, "duplicate_key_groups": n})
    return out


def full_report(con: duckdb.DuckDBPyConnection) -> dict:
    return {
        "row_counts": row_counts(con),
        "game_counts_per_season": game_counts_per_season(con),
        "box_score_vs_pbp_goals": box_score_vs_pbp_goals(con),
        "moneypuck_shots_vs_pbp_shots": moneypuck_shots_vs_pbp_shots(con),
        "orphan_player_ids": orphan_player_ids(con),
        "duplicate_rows": duplicate_rows(con),
    }
