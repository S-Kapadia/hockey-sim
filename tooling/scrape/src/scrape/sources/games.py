"""Per-game play-by-play and boxscore."""
from __future__ import annotations

import json
from pathlib import Path

import httpx

from ..cache import Cache
from ..config import DEFAULT_DATA_ROOT
from ..fetcher import fetch_and_cache
from ..manifest import Manifest
from ..ratelimit import RateLimiter


def pbp_url(game_id: int) -> str:
    return f"https://api-web.nhle.com/v1/gamecenter/{game_id}/play-by-play"


def boxscore_url(game_id: int) -> str:
    return f"https://api-web.nhle.com/v1/gamecenter/{game_id}/boxscore"


def pbp_path(game_id: int, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "nhl_web" / "pbp" / f"{game_id}.json.gz"


def boxscore_path(game_id: int, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "nhl_web" / "boxscore" / f"{game_id}.json.gz"


def fetch_pbp(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    game_id: int, season: str = "", force_refresh: bool = False,
) -> dict | None:
    url = pbp_url(game_id)
    path = pbp_path(game_id, cache.root)
    content = fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="nhl_web", kind="pbp", season=season, force_refresh=force_refresh,
    )
    return json.loads(content) if content else None


def fetch_boxscore(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    game_id: int, season: str = "", force_refresh: bool = False,
) -> dict | None:
    url = boxscore_url(game_id)
    path = boxscore_path(game_id, cache.root)
    content = fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="nhl_web", kind="boxscore", season=season, force_refresh=force_refresh,
    )
    return json.loads(content) if content else None
