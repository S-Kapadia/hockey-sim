"""Hockey-Reference award voting pages. Raw HTML only -- no table parsing in
this phase. Caller MUST use the hockey_reference rate limiter (<=15 req/min).

Uses the curl transport (http.fetch_via_curl), not httpx directly: verified
live that Hockey-Reference's WAF returns 403 to httpx but 200 to curl for the
identical URL/User-Agent -- a TLS/client-stack fingerprint issue, not
anything about request volume or headers (ENDPOINTS.md).
"""
from __future__ import annotations

from pathlib import Path

import httpx

from ..cache import Cache
from ..config import DEFAULT_DATA_ROOT
from ..fetcher import fetch_and_cache
from ..http import fetch_via_curl
from ..manifest import Manifest
from ..ratelimit import RateLimiter


def award_url(year: int) -> str:
    return f"https://www.hockey-reference.com/awards/voting-{year}.html"


def award_path(year: int, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "hockey_reference" / "awards" / f"voting_{year}.html.gz"


def fetch_award_voting(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    year: int, force_refresh: bool = False,
) -> bytes | None:
    url = award_url(year)
    path = award_path(year, cache.root)
    return fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="hockey_reference", kind="awards", season=str(year), force_refresh=force_refresh,
        transport=fetch_via_curl,
    )
