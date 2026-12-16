"""Creates/refreshes the DuckDB views over data/clean/*.parquet. The Parquet
files are the source of truth; reality.duckdb holds nothing but view
definitions, so it's cheap to rebuild and never goes stale relative to a
re-run of `reality build`.
"""
from __future__ import annotations

from pathlib import Path

import duckdb

PARTITIONED_TABLES = [
    "games", "events", "shifts", "player_game_stats", "goalie_game_stats", "rosters",
    "moneypuck_shots", "moneypuck_gamelevel_skaters", "moneypuck_gamelevel_goalies",
    "moneypuck_gamelevel_lines", "moneypuck_seasonsummary_skaters", "moneypuck_seasonsummary_goalies",
]
FLAT_TABLES = ["players", "draft_picks", "award_votes"]


def _posix(p: Path) -> str:
    return p.as_posix().replace("'", "''")


def create_views(con: duckdb.DuckDBPyConnection, clean_root: Path) -> list[str]:
    """Returns the list of table names that actually got a view (tables with
    no Parquet files yet -- nothing built -- are skipped, not errored)."""
    created = []
    for table in PARTITIONED_TABLES:
        table_dir = clean_root / table
        if not table_dir.exists() or not any(table_dir.glob("*/data.parquet")):
            continue
        glob = table_dir / "*" / "data.parquet"
        con.execute(
            f"CREATE OR REPLACE VIEW {table} AS "
            f"SELECT * FROM read_parquet('{_posix(glob)}', union_by_name=true)"
        )
        created.append(table)
    for table in FLAT_TABLES:
        path = clean_root / table / "data.parquet"
        if not path.exists():
            continue
        con.execute(f"CREATE OR REPLACE VIEW {table} AS SELECT * FROM read_parquet('{_posix(path)}')")
        created.append(table)
    return created


def connect(db_path: Path, clean_root: Path) -> duckdb.DuckDBPyConnection:
    db_path.parent.mkdir(parents=True, exist_ok=True)
    con = duckdb.connect(str(db_path))
    create_views(con, clean_root)
    return con
