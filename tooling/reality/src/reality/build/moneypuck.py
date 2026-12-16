"""moneypuck_shots, moneypuck_gamelevel_{skaters,goalies,lines}: straight
passthrough of MoneyPuck's own CSVs (124-157 columns; hand-enumerating every
column isn't worth it when the source is already a clean, well-typed table).
DuckDB's CSV type inference does the real work; this just unzips/gunzips and
tags each season.
"""
from __future__ import annotations

import os
import tempfile
from pathlib import Path

import duckdb
from tqdm import tqdm

from .. import config
from ..raw_io import extract_single_csv_from_zip, read_gz_bytes


def shots_path(year: str, raw_root: Path) -> Path:
    return raw_root / "moneypuck" / "shots" / f"{year}.zip.gz"


def gamelevel_path(group: str, year: str, raw_root: Path) -> Path:
    return raw_root / "moneypuck" / "seasonPlayersSummary" / group / f"{year}.zip.gz"


def _csv_to_parquet(csv_bytes: bytes, season: str, out_path: Path) -> int:
    """Writes one season's extracted CSV to `out_path` via DuckDB's
    read_csv_auto (handles the 100+ column type inference), tagging every row
    with the human season label."""
    out_path.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp_name = tempfile.mkstemp(suffix=".csv")
    try:
        with os.fdopen(fd, "wb") as f:
            f.write(csv_bytes)
        tmp_sql = tmp_name.replace("'", "''")
        out_sql = str(out_path).replace("'", "''")
        con = duckdb.connect()
        try:
            con.execute(
                f"COPY (SELECT *, '{season}' AS season "
                f"FROM read_csv_auto('{tmp_sql}')) "
                f"TO '{out_sql}' (FORMAT PARQUET)"
            )
            return con.execute(f"SELECT count(*) FROM read_parquet('{out_sql}')").fetchone()[0]
        finally:
            con.close()
    finally:
        os.remove(tmp_name)


def build_moneypuck_shots(raw_root: Path, clean_root: Path, seasons: list[str]) -> dict[str, int]:
    counts: dict[str, int] = {}
    for season in tqdm(seasons, desc="moneypuck_shots"):
        year = config.moneypuck_year(season)
        path = shots_path(year, raw_root)
        if not path.exists():
            continue
        csv_bytes = extract_single_csv_from_zip(path)
        out = clean_root / "moneypuck_shots" / f"season={season}" / "data.parquet"
        counts[season] = _csv_to_parquet(csv_bytes, season, out) if csv_bytes else 0
    return counts


def build_moneypuck_gamelevel(raw_root: Path, clean_root: Path, seasons: list[str]) -> dict[str, dict[str, int]]:
    counts: dict[str, dict[str, int]] = {}
    for season in tqdm(seasons, desc="moneypuck_gamelevel"):
        year = config.moneypuck_year(season)
        counts[season] = {}
        for group in ("skaters", "goalies", "lines"):
            path = gamelevel_path(group, year, raw_root)
            if not path.exists():
                counts[season][group] = 0
                continue
            csv_bytes = extract_single_csv_from_zip(path)
            out = clean_root / f"moneypuck_gamelevel_{group}" / f"season={season}" / "data.parquet"
            counts[season][group] = _csv_to_parquet(csv_bytes, season, out) if csv_bytes else 0
    return counts


def seasonsummary_path(stat: str, year: str, game_type: str, raw_root: Path) -> Path:
    return raw_root / "moneypuck" / "seasonSummary" / year / game_type / f"{stat}.csv.gz"


def build_moneypuck_seasonsummary(
    raw_root: Path, clean_root: Path, seasons: list[str], game_type: str = "regular",
) -> dict[str, dict[str, int]]:
    """moneypuck_seasonsummary_{skaters,goalies}: one row per player per season
    per `situation` (all/5on5/4on5/5on4/other), the per-player rate-stat table
    D2d's archetype clustering needs (11's "Archetype discovery" enabler) --
    distinct from moneypuck_gamelevel_* (per-game) and moneypuck_shots
    (per-shot). Unlike the zip-wrapped gamelevel/shots downloads, these are
    cached as plain gzip CSV, so no zip-unwrap step is needed."""
    counts: dict[str, dict[str, int]] = {}
    for season in tqdm(seasons, desc="moneypuck_seasonsummary"):
        year = config.moneypuck_year(season)
        counts[season] = {}
        for stat in ("skaters", "goalies"):
            path = seasonsummary_path(stat, year, game_type, raw_root)
            if not path.exists():
                counts[season][stat] = 0
                continue
            csv_bytes = read_gz_bytes(path)
            out = clean_root / f"moneypuck_seasonsummary_{stat}" / f"season={season}" / "data.parquet"
            counts[season][stat] = _csv_to_parquet(csv_bytes, season, out) if csv_bytes else 0
    return counts
