"""Rosters, built the way PROGRESS.md decided: for *completed* seasons, from
game `rosterSpots` (who actually dressed), not from `/v1/roster/{TEAM}/{SEASON}`
-- that endpoint silently returns empty arrays for some team-seasons (e.g.
Arizona's final 2023-24 season; see ENDPOINTS.md). `/v1/roster` is still
fetched and cached for whatever bio value it has, but it's never the only
source of a completed-season roster.

For the *current* (in-progress) season, this is inverted: we want the roster
as it stands right now -- traded/sent-down players removed, injured players
still included -- not a reconstruction from however many games happen to
have been played so far. So the current season uses `/v1/roster` directly
(roster_from_endpoint) and never touches game data at all.
"""
from __future__ import annotations

import json
from pathlib import Path

import httpx

from ..cache import Cache
from ..config import DEFAULT_DATA_ROOT, nhl_season_id
from ..fetcher import fetch_and_cache
from ..manifest import Manifest
from ..ratelimit import RateLimiter


def roster_endpoint_url(team: str, season_id: str) -> str:
    return f"https://api-web.nhle.com/v1/roster/{team}/{season_id}"


def roster_endpoint_path(team: str, season_id: str, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "nhl_web" / "roster" / f"{team}_{season_id}.json.gz"


def derived_roster_path(team: str, season_id: str, data_root: Path = DEFAULT_DATA_ROOT) -> Path:
    return data_root / "derived" / "rosters" / f"{team}_{season_id}.json.gz"


def fetch_roster_endpoint(
    client: httpx.Client, limiter: RateLimiter, manifest: Manifest, cache: Cache,
    team: str, season: str, force_refresh: bool = False,
) -> dict | None:
    season_id = nhl_season_id(season)
    url = roster_endpoint_url(team, season_id)
    path = roster_endpoint_path(team, season_id, cache.root)
    content = fetch_and_cache(
        client, limiter, manifest, cache, url, path,
        source="nhl_web", kind="roster", season=season, force_refresh=force_refresh,
    )
    return json.loads(content) if content else None


def team_id_for_game(game: dict, team_abbrev: str) -> int | None:
    """game: one entry from that team's own schedule games[] list."""
    if game["homeTeam"]["abbrev"] == team_abbrev:
        return game["homeTeam"]["id"]
    if game["awayTeam"]["abbrev"] == team_abbrev:
        return game["awayTeam"]["id"]
    return None


def dressed_players_from_rosterspots(pbp: dict, team_id: int) -> dict[int, dict]:
    """Pure function: one game's pbp JSON + the numeric teamId we care about
    -> {playerId: {firstName, lastName, positionCode, sweaterNumber}}."""
    out: dict[int, dict] = {}
    for spot in pbp.get("rosterSpots", []):
        if spot.get("teamId") != team_id:
            continue
        out[spot["playerId"]] = {
            "playerId": spot["playerId"],
            "firstName": spot["firstName"]["default"],
            "lastName": spot["lastName"]["default"],
            "positionCode": spot["positionCode"],
            "sweaterNumber": spot.get("sweaterNumber"),
        }
    return out


def build_team_season_roster(
    team: str, games: list[dict], pbp_by_game_id: dict[int, dict]
) -> dict[int, dict]:
    """Pure function. `games`: this team's games[] from its own schedule
    response. `pbp_by_game_id`: whatever pbp JSONs we have for those games
    (regular season + playoffs only -- gameType 2 or 3)."""
    roster: dict[int, dict] = {}
    for g in games:
        if g.get("gameType") not in (2, 3):
            continue
        pbp = pbp_by_game_id.get(g["id"])
        if pbp is None:
            continue
        team_id = team_id_for_game(g, team)
        if team_id is None:
            continue
        roster.update(dressed_players_from_rosterspots(pbp, team_id))
    return roster


def roster_from_endpoint(roster_endpoint: dict) -> dict[int, dict]:
    """Convert a raw /v1/roster/{TEAM}/{SEASON} response into the same
    {playerId: {...}} shape as dressed_players_from_rosterspots. Used for the
    *current* season only, where we want the roster as it stands right now
    (trades/send-downs already reflected, injured players still included) --
    not a reconstruction from however many games have been played so far."""
    out: dict[int, dict] = {}
    for group in ("forwards", "defensemen", "goalies"):
        for p in roster_endpoint.get(group, []):
            out[p["id"]] = {
                "playerId": p["id"],
                "firstName": p["firstName"]["default"],
                "lastName": p["lastName"]["default"],
                "positionCode": p["positionCode"],
                "sweaterNumber": p.get("sweaterNumber"),
            }
    return out


def union_with_roster_endpoint(dressed: dict[int, dict], roster_endpoint: dict | None) -> set[int]:
    """Player-ID discovery set for this team-season: dressed players (from
    rosterSpots) union whoever the roster endpoint lists (covers e.g. an
    injured current-season player who hasn't dressed yet but is on the books)."""
    ids = set(dressed.keys())
    if not roster_endpoint:
        return ids
    for group in ("forwards", "defensemen", "goalies"):
        for p in roster_endpoint.get(group, []):
            ids.add(p["id"])
    return ids


def write_derived_roster(cache: Cache, team: str, season: str, roster: dict[int, dict]) -> Path:
    season_id = nhl_season_id(season)
    path = derived_roster_path(team, season_id, cache.root)
    payload = json.dumps(
        {"team": team, "season": season, "players": list(roster.values())},
        indent=2,
    ).encode("utf-8")
    cache.write(path, payload)
    return path
