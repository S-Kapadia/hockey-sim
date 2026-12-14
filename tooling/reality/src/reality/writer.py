"""Single chokepoint for writing a clean table partition. One Parquet file per
(table, season) under data/clean/<table>/season=<season>/data.parquet -- hive-style
so DuckDB views can glob + partition-prune without an index.
"""
from __future__ import annotations

from pathlib import Path

import pyarrow as pa
import pyarrow.parquet as pq


def write_parquet(rows: list[dict], out_path: Path) -> int:
    """Writes `rows` (list of same-keyed dicts) to `out_path`, overwriting
    whatever was there. Writes nothing (and removes any stale file) if `rows`
    is empty -- an empty, zero-column Parquet file would break a glob read
    against sibling files that do have columns."""
    if not rows:
        out_path.unlink(missing_ok=True)
        return 0
    out_path.parent.mkdir(parents=True, exist_ok=True)
    table = pa.Table.from_pylist(rows)
    pq.write_table(table, out_path)
    return len(rows)
