"""Season schedule discovery -- the source of truth for game IDs.

Verified in ENDPOINTS.md: /v1/club-schedule-season/{TEAM}/{SEASON} returns a
team's full season (preseason + regular + playoffs). We loop over every team
that existed that season and dedup by game id (each game shows up once per
participating team).
"""
from __future__ import annotations

import json
from pathlib import Path

import httpx

from ..cache import Cache
from ..config import DEFAULT_DATA_ROOT, nhl_season_id, team_abbrevs_for_season
from ..fetcher import fetch_and_cache
from ..manifest import Manifest
from ..ratelimit import RateLimiter

BASE_URL = "https://api-web.nhle.com/v1/club-schedule-season"


def schedule_url(team: str, season_id: str) -> str:
    return f"{BASE_URL}/{team}/{season_id}"


def schedule_path(team: str, season_id: str, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "nhl_web" / "schedule" / f"{team}_{season_id}.json.gz"


def fetch_team_schedule(
    client: httpx.Client,
    limiter: RateLimiter,
    manifest: Manifest,
    cache: Cache,
    team: str,
    season: str,
    force_refresh: bool = False,
) -> dict | None:
    season_id = nhl_season_id(season)
    url = schedule_url(team, season_id)
    path = schedule_path(team, season_id, cache.root)
    content = fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="nhl_web", kind="schedule", season=season, force_refresh=force_refresh,
    )
    return json.loads(content) if content else None


def dedup_games(team_games: dict[str, list[dict]]) -> dict[int, dict]:
    """Pure function: {team: [game, ...]} -> {gameId: game}, deduped across teams."""
    games: dict[int, dict] = {}
    for game_list in team_games.values():
        for g in game_list:
            games[g["id"]] = g
    return games


def discover_season_games(
    client: httpx.Client,
    limiter: RateLimiter,
    manifest: Manifest,
    cache: Cache,
    season: str,
    force_refresh: bool = False,
) -> dict[int, dict]:
    """Returns {gameId: game} for every game (any gameType) of every team that
    existed in `season`, deduped. Callers filter by gameType as needed."""
    team_games: dict[str, list[dict]] = {}
    for team in team_abbrevs_for_season(season):
        data = fetch_team_schedule(client, limiter, manifest, cache, team, season, force_refresh)
        if data is not None:
            team_games[team] = data.get("games", [])
    return dedup_games(team_games)
