"""games: one row per regular-season/playoff game (gameType 2/3; preseason
excluded), deduped across both teams' schedule files.
"""
from __future__ import annotations

from pathlib import Path

from tqdm import tqdm

from .. import config
from ..raw_io import read_gz_json
from ..writer import write_parquet


def schedule_path(team: str, season_id: str, raw_root: Path) -> Path:
    return raw_root / "nhl_web" / "schedule" / f"{team}_{season_id}.json.gz"


def discover_games(raw_root: Path, season: str) -> dict[int, dict]:
    """Regular-season + playoff games for a season, deduped across both teams'
    schedule files. Shared with events/shifts/boxscore builders so they don't
    need the games table built first -- each builder is independently re-runnable."""
    season_id = config.nhl_season_id(season)
    games_by_id: dict[int, dict] = {}
    for team in config.team_abbrevs_for_season(season):
        data = read_gz_json(schedule_path(team, season_id, raw_root))
        if not data:
            continue
        for g in data.get("games", []):
            if g.get("gameType") in (2, 3):
                games_by_id[g["id"]] = g
    return games_by_id


def build_games(raw_root: Path, clean_root: Path, seasons: list[str]) -> dict[str, int]:
    counts: dict[str, int] = {}
    for season in tqdm(seasons, desc="games"):
        games_by_id = discover_games(raw_root, season)
        rows = []
        for gid, g in sorted(games_by_id.items()):
            away = g.get("awayTeam") or {}
            home = g.get("homeTeam") or {}
            rows.append({
                "game_id": gid,
                "season": season,
                "season_id": int(config.nhl_season_id(season)),
                "game_type": g.get("gameType"),
                "game_date": g.get("gameDate"),
                "venue": (g.get("venue") or {}).get("default"),
                "away_team_id": away.get("id"),
                "away_team_abbrev": away.get("abbrev"),
                "away_score": away.get("score"),
                "home_team_id": home.get("id"),
                "home_team_abbrev": home.get("abbrev"),
                "home_score": home.get("score"),
                "game_state": g.get("gameState"),
                "last_period_type": (g.get("gameOutcome") or {}).get("lastPeriodType"),
            })

        out = clean_root / "games" / f"season={season}" / "data.parquet"
        counts[season] = write_parquet(rows, out)
    return counts
