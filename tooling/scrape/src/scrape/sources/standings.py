"""Current team list + conference/division alignment (ENDPOINTS.md). One
small, targeted pull -- not part of the bulk `scrape all` run. Used by D2d to
verify 01's "current conference and division alignment, verify at build"
quick decision.
"""
from __future__ import annotations

from pathlib import Path

import httpx

from ..cache import Cache
from ..config import DEFAULT_DATA_ROOT
from ..fetcher import fetch_and_cache
from ..manifest import Manifest
from ..ratelimit import RateLimiter


def standings_now_url() -> str:
    return "https://api-web.nhle.com/v1/standings/now"


def standings_now_path(data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "nhl_web" / "standings" / "now.json.gz"


def fetch_standings_now(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    force_refresh: bool = False,
) -> bytes | None:
    url = standings_now_url()
    path = standings_now_path(cache.root)
    return fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="nhl_web", kind="standings", season="", force_refresh=force_refresh,
    )
