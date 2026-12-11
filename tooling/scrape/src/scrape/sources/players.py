"""Player landing pages -- fetched for every player that appears in any
roster, game, or prospect list in scope. Also the source of `draftDetails`
used to link draft picks to players (see drafts.py).
"""
from __future__ import annotations

import json
from pathlib import Path

import httpx

from ..cache import Cache
from ..config import DEFAULT_DATA_ROOT
from ..fetcher import fetch_and_cache
from ..manifest import Manifest
from ..ratelimit import RateLimiter


def player_landing_url(player_id: int) -> str:
    return f"https://api-web.nhle.com/v1/player/{player_id}/landing"


def player_landing_path(player_id: int, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "nhl_web" / "player" / f"{player_id}.json.gz"


def fetch_player_landing(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    player_id: int, force_refresh: bool = False,
) -> dict | None:
    url = player_landing_url(player_id)
    path = player_landing_path(player_id, cache.root)
    content = fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="nhl_web", kind="player", season="", force_refresh=force_refresh,
    )
    return json.loads(content) if content else None
