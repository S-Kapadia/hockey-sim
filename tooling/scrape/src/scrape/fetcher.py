"""The one function every source module uses to fetch-or-reuse a URL. Centralizing
this is what makes the scraper resumable, cached, rate-limited, and logged to the
manifest consistently across every source.
"""
from __future__ import annotations

from pathlib import Path

import httpx

from .cache import Cache
from .http import fetch as http_fetch
from .logging_setup import logger
from .manifest import Manifest, ManifestRow, now_iso
from .ratelimit import RateLimiter

_request_count = 0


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

    global _request_count

    limiter.acquire()
    _request_count += 1
    if _request_count % 100 == 0:
        logger.info(f"progress: {_request_count} network requests so far (last: {source}/{kind} {url})")
    try:
        resp = fetch_fn(client, url)
    except httpx.HTTPStatusError as exc:
        status = exc.response.status_code
        logger.warning(f"{status} {source}/{kind} {url}: {exc}")
        manifest.upsert(
            ManifestRow(
                url=url, source=source, kind=kind, season=season,
                status="not_found" if status == 404 else "failed",
                fetched_at=now_iso(), bytes=0, path=str(path), error=str(exc),
            )
        )
        return None
    except httpx.TransportError as exc:
        logger.warning(f"transport error {source}/{kind} {url}: {exc}")
        manifest.upsert(
            ManifestRow(
                url=url, source=source, kind=kind, season=season,
                status="failed", fetched_at=now_iso(), bytes=0, path=str(path), error=str(exc),
            )
        )
        return None
    except Exception:
        # Anything else (parse bug, encoding error, etc.) isn't a recognized
        # fetch failure -- log the full traceback before it propagates and
        # (likely) kills the run, so a silent stop still leaves evidence.
        logger.exception(f"unexpected error fetching {source}/{kind} {url}")
        raise

    content = resp.content
    size = cache.write(path, content)
    manifest.upsert(
        ManifestRow(
            url=url, source=source, kind=kind, season=season,
            status="ok", fetched_at=now_iso(), bytes=size, path=str(path), error="",
        )
    )
    return content
