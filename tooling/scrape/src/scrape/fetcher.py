"""The one function every source module uses to fetch-or-reuse a URL. Centralizing
this is what makes the scraper resumable, cached, rate-limited, and logged to the
manifest consistently across every source.
"""
from __future__ import annotations

from pathlib import Path

import httpx

from .cache import Cache
from .http import fetch as http_fetch
from .manifest import Manifest, ManifestRow, now_iso
from .ratelimit import RateLimiter


def fetch_and_cache(
    client: httpx.Client,
    limiter: RateLimiter,
    manifest: Manifest,
    cache: Cache,
    url: str,
    path: Path,
    source: str,
    kind: str,
    season: str = "",
    force_refresh: bool = False,
    transport=None,
) -> bytes | None:
    """Returns the raw (decompressed) response body, or None if the resource
    is missing (404) or the fetch failed after retries. Either outcome is
    recorded in the manifest so `scrape coverage`/`scrape retry-failed` can see it.

    `transport`, if given, replaces the default httpx-based `http_fetch` --
    used for hosts whose WAF fingerprints the TLS/HTTP client stack itself
    (see http.fetch_via_curl).
    """
    fetch_fn = transport or http_fetch
    if not force_refresh:
        cached = cache.read(path)
        if cached is not None:
            return cached

    limiter.acquire()
    try:
        resp = fetch_fn(client, url)
    except httpx.HTTPStatusError as exc:
        status = exc.response.status_code
        manifest.upsert(
            ManifestRow(
                url=url, source=source, kind=kind, season=season,
                status="not_found" if status == 404 else "failed",
                fetched_at=now_iso(), bytes=0, path=str(path), error=str(exc),
            )
        )
        return None
    except httpx.TransportError as exc:
        manifest.upsert(
            ManifestRow(
                url=url, source=source, kind=kind, season=season,
                status="failed", fetched_at=now_iso(), bytes=0, path=str(path), error=str(exc),
            )
        )
        return None

    content = resp.content
    size = cache.write(path, content)
    manifest.upsert(
        ManifestRow(
            url=url, source=source, kind=kind, season=season,
            status="ok", fetched_at=now_iso(), bytes=size, path=str(path), error="",
        )
    )
    return content
