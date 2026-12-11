"""Draft picks, 2015 onward. The draft-picks endpoint has no NHL `playerId`
(ENDPOINTS.md), so picks are linked to players after the fact via each
fetched player's landing-page `draftDetails`, joined on (year, overallPick).
Unlinked picks mean "never reached the NHL" -- kept, not dropped.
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


def draft_url(year: int) -> str:
    return f"https://api-web.nhle.com/v1/draft/picks/{year}/all"


def draft_path(year: int, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "nhl_web" / "draft" / f"{year}.json.gz"


def fetch_draft(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    year: int, force_refresh: bool = False,
) -> dict | None:
    url = draft_url(year)
    path = draft_path(year, cache.root)
    content = fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="nhl_web", kind="draft", season=str(year), force_refresh=force_refresh,
    )
    return json.loads(content) if content else None


def build_draft_key_index(player_landings: dict[int, dict]) -> dict[tuple[int, int], int]:
    """{playerId: landing} -> {(draftYear, overallPick): playerId}, from every
    player landing page that has a draftDetails block."""
    index: dict[tuple[int, int], int] = {}
    for player_id, landing in player_landings.items():
        dd = landing.get("draftDetails")
        if not dd:
            continue
        index[(dd["year"], dd["overallPick"])] = player_id
    return index


def link_picks(year: int, picks: list[dict], draft_key_index: dict[tuple[int, int], int]) -> list[dict]:
    """Pure function: attach playerId (or None) to each pick via the join index."""
    linked = []
    for pick in picks:
        player_id = draft_key_index.get((year, pick["overallPick"]))
        linked.append({**pick, "draftYear": year, "playerId": player_id})
    return linked
