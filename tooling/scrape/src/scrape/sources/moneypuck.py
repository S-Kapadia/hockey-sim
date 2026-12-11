"""MoneyPuck bulk downloads. Zips are cached as-is (raw bytes, gzip-wrapped on
top) -- unzipping/parsing is a later (D2) phase, not this one. Two hostnames
are both "moneypuck" per ENDPOINTS.md: moneypuck.com for season-summary CSVs,
peter-tanner.com for everything else.
"""
from __future__ import annotations

from pathlib import Path

import httpx

from ..cache import Cache
from ..config import DEFAULT_DATA_ROOT
from ..fetcher import fetch_and_cache
from ..manifest import Manifest
from ..ratelimit import RateLimiter

GAME_LEVEL_GROUPS = ("skaters", "goalies", "lines")
SEASON_SUMMARY_GAME_TYPES = ("regular", "playoffs")
SEASON_SUMMARY_STATS = ("skaters", "goalies", "teams", "lines")


def _path(*parts: str, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "moneypuck" / Path(*parts)


def shots_url(year: str) -> str:
    return f"https://peter-tanner.com/moneypuck/downloads/shots_{year}.zip"


def gamelevel_url(group: str, year: str) -> str:
    return f"https://peter-tanner.com/moneypuck/downloads/seasonPlayersSummary/{group}/{year}.zip"


def season_summary_url(year: str, game_type: str, stat: str) -> str:
    return f"https://moneypuck.com/moneypuck/playerData/seasonSummary/{year}/{game_type}/{stat}.csv"


def player_bios_url() -> str:
    return "https://moneypuck.com/moneypuck/playerData/playerBios/allPlayersLookup.csv"


def fetch_shots(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    year: str, force_refresh: bool = False,
) -> bytes | None:
    url = shots_url(year)
    path = _path("shots", f"{year}.zip.gz", data_root=cache.root)
    return fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="moneypuck", kind="shots", season=year, force_refresh=force_refresh,
    )


def fetch_gamelevel(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    group: str, year: str, force_refresh: bool = False,
) -> bytes | None:
    """group in GAME_LEVEL_GROUPS ("skaters"/"goalies"/"lines")."""
    url = gamelevel_url(group, year)
    path = _path("seasonPlayersSummary", group, f"{year}.zip.gz", data_root=cache.root)
    return fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="moneypuck", kind=f"gamelevel_{group}", season=year, force_refresh=force_refresh,
    )


def fetch_season_summary(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    year: str, game_type: str, stat: str, force_refresh: bool = False,
) -> bytes | None:
    """game_type in SEASON_SUMMARY_GAME_TYPES, stat in SEASON_SUMMARY_STATS."""
    url = season_summary_url(year, game_type, stat)
    path = _path("seasonSummary", year, game_type, f"{stat}.csv.gz", data_root=cache.root)
    return fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="moneypuck", kind=f"seasonSummary_{game_type}_{stat}", season=year, force_refresh=force_refresh,
    )


def fetch_player_bios(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    force_refresh: bool = False,
) -> bytes | None:
    url = player_bios_url()
    path = _path("playerBios", "allPlayersLookup.csv.gz", data_root=cache.root)
    return fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="moneypuck", kind="playerBios", season="", force_refresh=force_refresh,
    )
