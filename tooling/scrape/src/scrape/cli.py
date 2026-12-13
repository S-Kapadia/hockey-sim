"""`scrape` CLI. See tooling/scrape/ENDPOINTS.md for source documentation and
docs/PROGRESS.md for the decisions this implementation follows.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path
from typing import Optional

import typer
from tqdm import tqdm

# Windows consoles often default stdout/stderr to cp1252, which can't encode
# some real NHL data (e.g. accented player names like "Stuetzle"/"Stützle").
# Force UTF-8 so a print never crashes a long-running scrape.
for _stream in (sys.stdout, sys.stderr):
    if hasattr(_stream, "reconfigure"):
        _stream.reconfigure(encoding="utf-8", errors="replace")

from . import coverage as coverage_mod
from .cache import Cache
from .config import (
    ALL_SEASONS,
    AWARD_YEARS,
    CURRENT_SEASON,
    CURRENT_TEAMS,
    DEFAULT_DATA_ROOT,
    DRAFT_YEARS,
    hr_award_year,
    moneypuck_year,
    nhl_season_id,
    team_abbrevs_for_season,
)
from .fetcher import fetch_and_cache
from .http import fetch_via_curl, make_client
from .logging_setup import setup_logging
from .manifest import Manifest
from .ratelimit import RateLimiter
from .sources import awards as awards_src
from .sources import drafts as drafts_src
from .sources import games as games_src
from .sources import moneypuck as moneypuck_src
from .sources import players as players_src
from .sources import prospects as prospects_src
from .sources import rosters as rosters_src
from .sources import schedule as schedule_src
from .sources import shifts as shifts_src

app = typer.Typer(help="hockey-sim raw data scraper", no_args_is_help=True)

DATA_ROOT_OPT = typer.Option(str(DEFAULT_DATA_ROOT), "--data-root", help="Root dir for data/raw")
REFRESH_OPT = typer.Option(False, "--refresh", help="Re-fetch even if already cached")
SEASON_OPT = typer.Option(None, "--season", help='Single season, e.g. "2023-24"')
ALL_OPT = typer.Option(False, "--all", help="Run for every season in scope")


class Ctx:
    def __init__(self, data_root: str, refresh: bool) -> None:
        self.refresh = refresh
        self.cache = Cache(Path(data_root))
        self.manifest = Manifest(Path(data_root) / "manifest.csv")
        self.client = make_client()
        setup_logging(Path(data_root).parent / "logs")
        # Rate limits per ENDPOINTS.md / CLAUDE.md: NHL APIs ~1-2 req/s,
        # Hockey-Reference <=15/min, MoneyPuck just a handful of downloads.
        self.nhl_web = RateLimiter(1.5)
        self.nhl_stats = RateLimiter(1.5)
        self.hockey_ref = RateLimiter(15 / 60)
        self.moneypuck = RateLimiter(1.0)


def _seasons(season: Optional[str], use_all: bool) -> list[str]:
    if use_all:
        return ALL_SEASONS
    if season:
        return [season]
    raise typer.BadParameter("pass --season SEASON or --all")


@app.command()
def verify(data_root: str = DATA_ROOT_OPT) -> None:
    """Fetch one live sample from every source (connectivity/caching smoke test).

    The authoritative Step-1 documentation is tooling/scrape/ENDPOINTS.md --
    this command doesn't regenerate it, it just proves the plumbing works.
    """
    ctx = Ctx(data_root, refresh=False)
    typer.echo("nhl_web: schedule, pbp, boxscore, roster, prospects, player, draft...")
    schedule_src.fetch_team_schedule(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, "TOR", "2023-24")
    games_src.fetch_pbp(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, 2023020001, "2023-24")
    games_src.fetch_boxscore(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, 2023020001, "2023-24")
    rosters_src.fetch_roster_endpoint(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, "TOR", "2023-24")
    prospects_src.fetch_team_prospects(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, "TOR")
    players_src.fetch_player_landing(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, 8478402)
    drafts_src.fetch_draft(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, 2023)
    typer.echo("nhl_stats: shiftchart...")
    shifts_src.fetch_shiftchart(ctx.client, ctx.nhl_stats, ctx.manifest, ctx.cache, 2023020001, "2023-24")
    typer.echo("moneypuck: player bios...")
    moneypuck_src.fetch_player_bios(ctx.client, ctx.moneypuck, ctx.manifest, ctx.cache)
    typer.echo("hockey_reference: voting-2023...")
    awards_src.fetch_award_voting(ctx.client, ctx.hockey_ref, ctx.manifest, ctx.cache, 2023)
    typer.echo("OK -- see tooling/scrape/ENDPOINTS.md for documented shapes.")


@app.command()
def moneypuck(data_root: str = DATA_ROOT_OPT, refresh: bool = REFRESH_OPT) -> None:
    ctx = Ctx(data_root, refresh)
    for season in tqdm(ALL_SEASONS, desc="moneypuck seasons"):
        year = moneypuck_year(season)
        moneypuck_src.fetch_shots(ctx.client, ctx.moneypuck, ctx.manifest, ctx.cache, year, ctx.refresh)
        for group in moneypuck_src.GAME_LEVEL_GROUPS:
            moneypuck_src.fetch_gamelevel(ctx.client, ctx.moneypuck, ctx.manifest, ctx.cache, group, year, ctx.refresh)
        for gt in moneypuck_src.SEASON_SUMMARY_GAME_TYPES:
            for stat in moneypuck_src.SEASON_SUMMARY_STATS:
                moneypuck_src.fetch_season_summary(
                    ctx.client, ctx.moneypuck, ctx.manifest, ctx.cache, year, gt, stat, ctx.refresh
                )
    moneypuck_src.fetch_player_bios(ctx.client, ctx.moneypuck, ctx.manifest, ctx.cache, ctx.refresh)
    typer.echo("moneypuck done")


@app.command()
def schedule(
    season: Optional[str] = SEASON_OPT,
    all: bool = ALL_OPT,
    data_root: str = DATA_ROOT_OPT,
    refresh: bool = REFRESH_OPT,
) -> None:
    ctx = Ctx(data_root, refresh)
    for s in _seasons(season, all):
        games_map = schedule_src.discover_season_games(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, s, ctx.refresh)
        typer.echo(f"{s}: discovered {len(games_map)} games")


@app.command()
def games(
    season: Optional[str] = SEASON_OPT,
    all: bool = ALL_OPT,
    kinds: str = typer.Option("pbp,boxscore,shifts", help="Comma-separated subset of pbp,boxscore,shifts"),
    data_root: str = DATA_ROOT_OPT,
    refresh: bool = REFRESH_OPT,
) -> None:
    ctx = Ctx(data_root, refresh)
    kind_set = set(kinds.split(","))
    for s in _seasons(season, all):
        games_map = schedule_src.discover_season_games(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, s, False)
        ids = sorted(gid for gid, g in games_map.items() if g.get("gameType") in (2, 3))
        for gid in tqdm(ids, desc=f"{s} games"):
            if "pbp" in kind_set:
                games_src.fetch_pbp(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, gid, s, ctx.refresh)
            if "boxscore" in kind_set:
                games_src.fetch_boxscore(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, gid, s, ctx.refresh)
            if "shifts" in kind_set:
                shifts_src.fetch_shiftchart(ctx.client, ctx.nhl_stats, ctx.manifest, ctx.cache, gid, s, ctx.refresh)


@app.command()
def rosters(
    season: Optional[str] = SEASON_OPT,
    all: bool = ALL_OPT,
    data_root: str = DATA_ROOT_OPT,
    refresh: bool = REFRESH_OPT,
) -> None:
    """Completed seasons: build the roster from game rosterSpots (who actually
    dressed); /v1/roster is fetched/cached too but only for bio enrichment.
    Current season (CURRENT_SEASON): use /v1/roster directly instead -- the
    roster as it stands now (trades/send-downs reflected, injured players
    included), not a reconstruction from games played so far. No game data
    is touched for the current season."""
    ctx = Ctx(data_root, refresh)
    for s in _seasons(season, all):
        teams = team_abbrevs_for_season(s)
        if s == CURRENT_SEASON:
            for team in tqdm(teams, desc=f"{s} rosters (current, /v1/roster only)"):
                roster_ep = rosters_src.fetch_roster_endpoint(
                    ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, team, s, ctx.refresh
                )
                current = rosters_src.roster_from_endpoint(roster_ep) if roster_ep else {}
                rosters_src.write_derived_roster(ctx.cache, team, s, current)
            typer.echo(f"{s}: current rosters fetched for {len(teams)} teams (no game data touched)")
            continue

        games_map = schedule_src.discover_season_games(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, s, False)
        for team in tqdm(teams, desc=f"{s} rosters"):
            rosters_src.fetch_roster_endpoint(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, team, s, ctx.refresh)
            team_games = [
                g for g in games_map.values()
                if g.get("gameType") in (2, 3)
                and (g.get("homeTeam", {}).get("abbrev") == team or g.get("awayTeam", {}).get("abbrev") == team)
            ]
            pbp_by_id = {}
            for g in team_games:
                pbp = games_src.fetch_pbp(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, g["id"], s, False)
                if pbp is not None:
                    pbp_by_id[g["id"]] = pbp
            dressed = rosters_src.build_team_season_roster(team, team_games, pbp_by_id)
            rosters_src.write_derived_roster(ctx.cache, team, s, dressed)
        typer.echo(f"{s}: rosters derived for {len(teams)} teams")


@app.command()
def prospects(data_root: str = DATA_ROOT_OPT, refresh: bool = REFRESH_OPT) -> None:
    """Direct /v1/prospects/{TEAM} for every current team, plus the
    draft-pick-based fallback for Utah (see ENDPOINTS.md)."""
    ctx = Ctx(data_root, refresh)
    for team in tqdm(CURRENT_TEAMS, desc="prospects"):
        prospects_src.fetch_team_prospects(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, team, ctx.refresh)
    _compute_utah_prospect_fallback(ctx)
    typer.echo("prospects done")


def _compute_utah_prospect_fallback(ctx: Ctx) -> None:
    """Best-effort: only produces output once drafts + rosters + players have
    been fetched (uses whatever is already cached; never fetches itself)."""
    picks_by_year: dict[int, list[dict]] = {}
    player_landings: dict[int, dict] = {}

    player_dir = ctx.cache.root / "nhl_web" / "player"
    if player_dir.exists():
        for f in player_dir.glob("*.json.gz"):
            player_id = int(f.stem.removesuffix(".json"))
            content = ctx.cache.read(f)
            if content:
                player_landings[player_id] = json.loads(content)

    draft_index = drafts_src.build_draft_key_index(player_landings)

    for year in DRAFT_YEARS:
        content = ctx.cache.read(drafts_src.draft_path(year, ctx.cache.root))
        if not content:
            continue
        data = json.loads(content)
        picks_by_year[year] = drafts_src.link_picks(year, data.get("picks", []), draft_index)

    dressed_player_ids: set[int] = set()
    roster_dir = ctx.cache.root / "derived" / "rosters"
    if roster_dir.exists():
        for f in roster_dir.glob("*.json.gz"):
            content = ctx.cache.read(f)
            if content:
                data = json.loads(content)
                dressed_player_ids.update(p["playerId"] for p in data["players"])

    fallback_picks = prospects_src.utah_prospect_fallback(picks_by_year, dressed_player_ids)
    prospects_src.write_derived_prospects_fallback(ctx.cache, "UTA", fallback_picks)
    typer.echo(f"Utah prospect fallback: {len(fallback_picks)} picks (from {len(picks_by_year)} draft years cached)")


@app.command()
def drafts(data_root: str = DATA_ROOT_OPT, refresh: bool = REFRESH_OPT) -> None:
    ctx = Ctx(data_root, refresh)
    for year in tqdm(DRAFT_YEARS, desc="drafts"):
        drafts_src.fetch_draft(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, year, ctx.refresh)
    typer.echo("drafts done")


@app.command()
def players(
    season: Optional[str] = SEASON_OPT,
    all: bool = ALL_OPT,
    data_root: str = DATA_ROOT_OPT,
    refresh: bool = REFRESH_OPT,
) -> None:
    """Landing page for every player discovered via rosters (for the
    requested seasons) or current-team prospects lists."""
    ctx = Ctx(data_root, refresh)
    seasons = _seasons(season, all)
    player_ids: set[int] = set()
    for s in seasons:
        season_id = nhl_season_id(s)
        for team in team_abbrevs_for_season(s):
            content = ctx.cache.read(rosters_src.derived_roster_path(team, season_id, ctx.cache.root))
            if content:
                data = json.loads(content)
                player_ids.update(p["playerId"] for p in data["players"])
    for team in CURRENT_TEAMS:
        content = ctx.cache.read(prospects_src.prospects_path(team, ctx.cache.root))
        if content:
            data = json.loads(content)
            for group in ("forwards", "defensemen", "goalies"):
                player_ids.update(p["id"] for p in data.get(group, []))
    typer.echo(f"fetching landing pages for {len(player_ids)} players")
    for pid in tqdm(sorted(player_ids)):
        players_src.fetch_player_landing(ctx.client, ctx.nhl_web, ctx.manifest, ctx.cache, pid, ctx.refresh)


@app.command()
def awards(data_root: str = DATA_ROOT_OPT, refresh: bool = REFRESH_OPT) -> None:
    ctx = Ctx(data_root, refresh)
    for year in tqdm(AWARD_YEARS, desc="hockey-reference awards"):
        awards_src.fetch_award_voting(ctx.client, ctx.hockey_ref, ctx.manifest, ctx.cache, year, ctx.refresh)
    typer.echo("awards done")


@app.command(name="all")
def run_all(data_root: str = DATA_ROOT_OPT, refresh: bool = REFRESH_OPT) -> None:
    moneypuck(data_root=data_root, refresh=refresh)
    for s in ALL_SEASONS:
        schedule(season=s, all=False, data_root=data_root, refresh=refresh)
        # CURRENT_SEASON is in progress -- scope is rosters/prospects/players
        # only, never games/pbp/boxscore/shifts (see rosters() docstring).
        if s != CURRENT_SEASON:
            games(season=s, all=False, kinds="pbp,boxscore,shifts", data_root=data_root, refresh=refresh)
        rosters(season=s, all=False, data_root=data_root, refresh=refresh)
    drafts(data_root=data_root, refresh=refresh)
    prospects(data_root=data_root, refresh=refresh)
    players(season=None, all=True, data_root=data_root, refresh=refresh)
    awards(data_root=data_root, refresh=refresh)
    typer.echo("scrape all: done")


@app.command()
def coverage(
    season: Optional[str] = SEASON_OPT,
    all: bool = ALL_OPT,
    data_root: str = DATA_ROOT_OPT,
) -> None:
    ctx = Ctx(data_root, refresh=False)
    for s in _seasons(season, all):
        report = coverage_mod.season_coverage(s, ctx.manifest, ctx.cache)
        typer.echo(coverage_mod.render_season_coverage(report))


@app.command(name="retry-failed")
def retry_failed(data_root: str = DATA_ROOT_OPT) -> None:
    ctx = Ctx(data_root, refresh=False)
    limiter_by_source = {
        "nhl_web": ctx.nhl_web,
        "nhl_stats": ctx.nhl_stats,
        "hockey_reference": ctx.hockey_ref,
        "moneypuck": ctx.moneypuck,
    }
    failed = ctx.manifest.failed()
    typer.echo(f"retrying {len(failed)} failed fetches")
    for row in tqdm(failed):
        limiter = limiter_by_source.get(row["source"], ctx.nhl_web)
        transport = fetch_via_curl if row["source"] == "hockey_reference" else None
        fetch_and_cache(
            ctx.client, limiter, ctx.manifest, ctx.cache,
            url=row["url"], path=Path(row["path"]), source=row["source"],
            kind=row["kind"], season=row.get("season", ""), force_refresh=False,
            transport=transport,
        )


if __name__ == "__main__":
    app()
