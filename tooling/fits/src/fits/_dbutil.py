"""Shared DuckDB-over-clean-parquet connection helper for fits modules --
factored out of base_rates.open_con since D2d adds several more modules that
need the same "clean/<table>/... -> view" setup (players/rosters/draft_picks
are flat, single-file tables; most others are season-partitioned).
"""
from __future__ import annotations

import duckdb

from . import config

FLAT_TABLES = {"players", "draft_picks", "award_votes"}


def _glob(table: str) -> str:
    if table in FLAT_TABLES:
        return (config.DEFAULT_CLEAN_ROOT / table / "data.parquet").as_posix()
    return (config.DEFAULT_CLEAN_ROOT / table / "*" / "data.parquet").as_posix()


def open_con(tables: list[str]) -> duckdb.DuckDBPyConnection:
    con = duckdb.connect(":memory:")
    for t in tables:
        con.execute(f"CREATE VIEW {t} AS SELECT * FROM read_parquet('{_glob(t)}', union_by_name=true)")
    return con
