"""Per-game shift charts (NHL stats API)."""
from __future__ import annotations

import json
from pathlib import Path

import httpx

from ..cache import Cache
from ..config import DEFAULT_DATA_ROOT
from ..fetcher import fetch_and_cache
from ..manifest import Manifest
from ..ratelimit import RateLimiter


def shiftchart_url(game_id: int) -> str:
    return f"https://api.nhle.com/stats/rest/en/shiftcharts?cayenneExp=gameId={game_id}"


def shiftchart_path(game_id: int, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "nhl_stats" / "shiftcharts" / f"{game_id}.json.gz"


def fetch_shiftchart(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    game_id: int, season: str = "", force_refresh: bool = False,
) -> dict | None:
    url = shiftchart_url(game_id)
    path = shiftchart_path(game_id, cache.root)
    content = fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="nhl_stats", kind="shiftchart", season=season, force_refresh=force_refresh,
    )
    return json.loads(content) if content else None
