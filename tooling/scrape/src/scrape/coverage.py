"""`scrape coverage`: for a season, how much of the expected data is actually
cached, by source/kind. Reads the manifest (per-URL status) and already-cached
schedule/roster files on disk -- no network calls.
"""
from __future__ import annotations

import json
from dataclasses import dataclass

from .cache import Cache
from .config import CURRENT_SEASON, hr_award_year, moneypuck_year, nhl_season_id, team_abbrevs_for_season
from .manifest import Manifest
from .sources import awards, games, moneypuck, players, rosters, schedule, shifts


def _status(manifest: Manifest, url: str) -> str:
    row = manifest.get(url)
    return row["status"] if row else "missing"


def load_cached_schedule(cache: Cache, team: str, season: str) -> dict | None:
    season_id = nhl_season_id(season)
    content = cache.read(schedule.schedule_path(team, season_id, cache.root))
    return json.loads(content) if content else None


@dataclass
class ItemCounts:
    ok: int = 0
    total: int = 0

    def __str__(self) -> str:
        mark = "OK" if self.total > 0 and self.ok == self.total else ".."
        return f"{self.ok}/{self.total} {mark}"


def season_coverage(season: str, manifest: Manifest, cache: Cache) -> dict:
    teams = team_abbrevs_for_season(season)
    season_id = nhl_season_id(season)

    schedule_counts = ItemCounts(total=len(teams))
    discovered: dict[int, dict] = {}
    for team in teams:
        data = load_cached_schedule(cache, team, season)
        if data is not None:
            schedule_counts.ok += 1
            for g in data.get("games", []):
                discovered[g["id"]] = g

    # CURRENT_SEASON is in progress -- scope is rosters/prospects/players
    # only, games/pbp/boxscore/shifts are never fetched for it (see
    # cli.rosters() docstring), so don't report on them either.
    reg_count = playoff_count = None
    pbp = boxscore = shift = None
    if season != CURRENT_SEASON:
        game_ids = [gid for gid, g in discovered.items() if g.get("gameType") in (2, 3)]
        reg_count = sum(1 for g in discovered.values() if g.get("gameType") == 2)
        playoff_count = sum(1 for g in discovered.values() if g.get("gameType") == 3)

        pbp = ItemCounts(total=len(game_ids))
        boxscore = ItemCounts(total=len(game_ids))
        shift = ItemCounts(total=len(game_ids))
        for gid in game_ids:
            if _status(manifest, games.pbp_url(gid)) == "ok":
                pbp.ok += 1
            if _status(manifest, games.boxscore_url(gid)) == "ok":
                boxscore.ok += 1
            if _status(manifest, shifts.shiftchart_url(gid)) == "ok":
                shift.ok += 1

    roster_counts = ItemCounts(total=len(teams))
    discovered_players: set[int] = set()
    for team in teams:
        content = cache.read(rosters.derived_roster_path(team, season_id, cache.root))
        if content:
            roster_counts.ok += 1
            data = json.loads(content)
            discovered_players.update(p["playerId"] for p in data["players"])

    player_counts = ItemCounts(total=len(discovered_players))
    for pid in discovered_players:
        if _status(manifest, players.player_landing_url(pid)) == "ok":
            player_counts.ok += 1

    mp_year = moneypuck_year(season)
    moneypuck_items = {"shots": _status(manifest, moneypuck.shots_url(mp_year))}
    for group in moneypuck.GAME_LEVEL_GROUPS:
        moneypuck_items[f"gamelevel_{group}"] = _status(manifest, moneypuck.gamelevel_url(group, mp_year))
    for gt in moneypuck.SEASON_SUMMARY_GAME_TYPES:
        for stat in moneypuck.SEASON_SUMMARY_STATS:
            moneypuck_items[f"seasonSummary_{gt}_{stat}"] = _status(
                manifest, moneypuck.season_summary_url(mp_year, gt, stat)
            )

    award_year = hr_award_year(season)
    award_status = _status(manifest, awards.award_url(award_year))

    season_tags = {season, mp_year, str(award_year)}
    failed = [r for r in manifest.all_rows() if r["status"] == "failed" and r.get("season") in season_tags]

    return {
        "season": season,
        "schedule": schedule_counts,
        "games_regular": reg_count,
        "games_playoffs": playoff_count,
        "pbp": pbp,
        "boxscore": boxscore,
        "shifts": shift,
        "rosters": roster_counts,
        "players": player_counts,
        "moneypuck": moneypuck_items,
        "award_year": award_year,
        "award_status": award_status,
        "failed": failed,
    }


def render_season_coverage(report: dict) -> str:
    lines = [f"Season {report['season']}:"]
    lines.append(f"  schedule:  {report['schedule']} teams")
    if report["pbp"] is None:
        lines.append("  games/pbp/boxscore/shifts: out of scope for the current season (rosters/prospects/players only)")
    else:
        lines.append(f"  games:     {report['games_regular']} regular, {report['games_playoffs']} playoffs discovered")
        lines.append(f"  pbp:       {report['pbp']}")
        lines.append(f"  boxscore:  {report['boxscore']}")
        lines.append(f"  shifts:    {report['shifts']}")
    lines.append(f"  rosters:   {report['rosters']} teams (derived from rosterSpots)")
    lines.append(f"  players:   {report['players']} (landing pages, of players discovered via rosters)")
    lines.append("  moneypuck:")
    for k, v in report["moneypuck"].items():
        lines.append(f"    {k}: {v}")
    lines.append(f"  hockey-reference voting-{report['award_year']}.html: {report['award_status']}")
    if report["failed"]:
        lines.append(f"  FAILED ({len(report['failed'])}):")
        for row in report["failed"][:20]:
            lines.append(f"    {row['url']} -- {row['error'][:120]}")
    return "\n".join(lines)
