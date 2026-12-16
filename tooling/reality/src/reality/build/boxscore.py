"""player_game_stats (skaters, forwards+defense) and goalie_game_stats, both
one row per player per game, from the boxscore's playerByGameStats block.
"""
from __future__ import annotations

from pathlib import Path

from tqdm import tqdm

from ..raw_io import read_gz_json
from ..writer import write_parquet
from .games import discover_games


def boxscore_path(game_id: int, raw_root: Path) -> Path:
    return raw_root / "nhl_web" / "boxscore" / f"{game_id}.json.gz"


def _flatten_skater(game_id: int, season: str, team_id: int | None, is_home: bool, p: dict) -> dict:
    return {
        "game_id": game_id,
        "season": season,
        "player_id": p.get("playerId"),
        "team_id": team_id,
        "is_home": is_home,
        "sweater_number": p.get("sweaterNumber"),
        "position": p.get("position"),
        "goals": p.get("goals"),
        "assists": p.get("assists"),
        "points": p.get("points"),
        "plus_minus": p.get("plusMinus"),
        "pim": p.get("pim"),
        "hits": p.get("hits"),
        "power_play_goals": p.get("powerPlayGoals"),
        "sog": p.get("sog"),
        "faceoff_winning_pctg": p.get("faceoffWinningPctg"),
        "toi": p.get("toi"),
        "blocked_shots": p.get("blockedShots"),
        "shifts": p.get("shifts"),
        "giveaways": p.get("giveaways"),
        "takeaways": p.get("takeaways"),
    }


def _flatten_goalie(game_id: int, season: str, team_id: int | None, is_home: bool, p: dict) -> dict:
    return {
        "game_id": game_id,
        "season": season,
        "player_id": p.get("playerId"),
        "team_id": team_id,
        "is_home": is_home,
        "sweater_number": p.get("sweaterNumber"),
        "even_strength_shots_against": p.get("evenStrengthShotsAgainst"),
        "power_play_shots_against": p.get("powerPlayShotsAgainst"),
        "shorthanded_shots_against": p.get("shorthandedShotsAgainst"),
        "save_shots_against": p.get("saveShotsAgainst"),
        "save_pctg": p.get("savePctg"),
        "even_strength_goals_against": p.get("evenStrengthGoalsAgainst"),
        "power_play_goals_against": p.get("powerPlayGoalsAgainst"),
        "shorthanded_goals_against": p.get("shorthandedGoalsAgainst"),
        "pim": p.get("pim"),
        "goals_against": p.get("goalsAgainst"),
        "toi": p.get("toi"),
        "starter": p.get("starter"),
        "decision": p.get("decision"),
        "shots_against": p.get("shotsAgainst"),
        "saves": p.get("saves"),
    }


def build_boxscores(raw_root: Path, clean_root: Path, seasons: list[str]) -> dict[str, dict[str, int]]:
    counts: dict[str, dict[str, int]] = {}
    for season in tqdm(seasons, desc="boxscore"):
        games_by_id = discover_games(raw_root, season)
        skater_rows: list[dict] = []
        goalie_rows: list[dict] = []
        for gid in sorted(games_by_id):
            box = read_gz_json(boxscore_path(gid, raw_root))
            if not box:
                continue
            pbgs = box.get("playerByGameStats") or {}
            away_id = (box.get("awayTeam") or {}).get("id")
            home_id = (box.get("homeTeam") or {}).get("id")
            for side, team_id, is_home in (("awayTeam", away_id, False), ("homeTeam", home_id, True)):
                side_stats = pbgs.get(side) or {}
                for group in ("forwards", "defense"):
                    for p in side_stats.get(group, []):
                        skater_rows.append(_flatten_skater(gid, season, team_id, is_home, p))
                for p in side_stats.get("goalies", []):
                    goalie_rows.append(_flatten_goalie(gid, season, team_id, is_home, p))

        skater_out = clean_root / "player_game_stats" / f"season={season}" / "data.parquet"
        goalie_out = clean_root / "goalie_game_stats" / f"season={season}" / "data.parquet"
        counts[season] = {
            "player_game_stats": write_parquet(skater_rows, skater_out),
            "goalie_game_stats": write_parquet(goalie_rows, goalie_out),
        }
    return counts
