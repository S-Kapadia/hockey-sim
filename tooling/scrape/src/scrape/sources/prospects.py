"""Team prospect pools. `/v1/prospects/UTA` and `/v1/prospects/ARI` both
return empty arrays live (ENDPOINTS.md) -- for that one franchise, the
prospect pool is instead derived from its recent draft picks that haven't
reached the NHL yet (via drafts.link_picks + rosters' dressed-player IDs).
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

RELOCATED_FRANCHISE_ABBREVS = ("ARI", "UTA")


def prospects_url(team: str) -> str:
    return f"https://api-web.nhle.com/v1/prospects/{team}"


def prospects_path(team: str, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "nhl_web" / "prospects" / f"{team}.json.gz"


def derived_prospects_fallback_path(team: str, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "derived" / "prospects" / f"{team}_fallback.json.gz"


def fetch_team_prospects(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    team: str, force_refresh: bool = False,
) -> dict | None:
    url = prospects_url(team)
    path = prospects_path(team, cache.root)
    content = fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="nhl_web", kind="prospects", season="", force_refresh=force_refresh,
    )
    return json.loads(content) if content else None


def is_empty_prospects(data: dict | None) -> bool:
    if not data:
        return True
    return not data.get("forwards") and not data.get("defensemen") and not data.get("goalies")


def utah_prospect_fallback(
    linked_picks_by_year: dict[int, list[dict]], dressed_player_ids: set[int]
) -> list[dict]:
    """Pure function. `linked_picks_by_year`: {year: [pick with playerId, ...]}
    from drafts.link_picks. Keep ARI/UTA picks whose player (if linked at all)
    has never dressed for an NHL game -- i.e. still a prospect, not a bust we
    can't tell apart from one who made it."""
    out = []
    for year, picks in linked_picks_by_year.items():
        for pick in picks:
            if pick.get("teamAbbrev") not in RELOCATED_FRANCHISE_ABBREVS:
                continue
            if pick.get("playerId") in dressed_player_ids:
                continue
            out.append(pick)
    return out


def write_derived_prospects_fallback(cache: Cache, team: str, picks: list[dict]) -> Path:
    path = derived_prospects_fallback_path(team, cache.root)
    payload = json.dumps({"team": team, "source": "draft_picks_fallback", "picks": picks}, indent=2).encode("utf-8")
    cache.write(path, payload)
    return path
