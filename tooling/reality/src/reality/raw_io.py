"""Readers for scrape's on-disk cache. Every raw file is gzip-wrapped regardless
of its underlying content (scrape.cache.Cache writes everything through gzip),
so every reader here starts the same way: decompress, then parse.
"""
from __future__ import annotations

import gzip
import io
import json
import zipfile
from pathlib import Path


def read_gz_bytes(path: Path) -> bytes | None:
    if not path.exists():
        return None
    with gzip.open(path, "rb") as f:
        return f.read()


def read_gz_json(path: Path) -> dict | None:
    raw = read_gz_bytes(path)
    return json.loads(raw) if raw is not None else None


def read_gz_text(path: Path) -> str | None:
    raw = read_gz_bytes(path)
    return raw.decode("utf-8", errors="replace") if raw is not None else None


def extract_single_csv_from_zip(path: Path) -> bytes | None:
    """MoneyPuck's shots/gamelevel downloads are ZIPs (one CSV inside, under a
    long internal path we don't rely on) gzip-wrapped by the cache on top --
    double unwrap: gunzip, then pull the one .csv member out of the zip."""
    raw = read_gz_bytes(path)
    if raw is None:
        return None
    with zipfile.ZipFile(io.BytesIO(raw)) as zf:
        inner = next(n for n in zf.namelist() if n.lower().endswith(".csv"))
        return zf.read(inner)
