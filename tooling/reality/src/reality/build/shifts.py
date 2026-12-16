"""shifts: one row per player shift, from the NHL Stats API shift charts."""
from __future__ import annotations

from pathlib import Path

from tqdm import tqdm

from ..raw_io import read_gz_json
from ..writer import write_parquet
from .games import discover_games


def shiftchart_path(game_id: int, raw_root: Path) -> Path:
    return raw_root / "nhl_stats" / "shiftcharts" / f"{game_id}.json.gz"


def _flatten_shift(game_id: int, season: str, s: dict) -> dict:
    return {
        "game_id": game_id,
        "season": season,
        "shift_id": s.get("id"),
        "player_id": s.get("playerId"),
        "team_id": s.get("teamId"),
        "team_abbrev": s.get("teamAbbrev"),
        "period": s.get("period"),
        "shift_number": s.get("shiftNumber"),
        "start_time": s.get("startTime"),
        "end_time": s.get("endTime"),
        "duration": s.get("duration"),
        "type_code": s.get("typeCode"),
        "event_number": s.get("eventNumber"),
    }


def build_shifts(raw_root: Path, clean_root: Path, seasons: list[str]) -> dict[str, int]:
    counts: dict[str, int] = {}
    for season in tqdm(seasons, desc="shifts"):
        games_by_id = discover_games(raw_root, season)
        rows = []
        for gid in sorted(games_by_id):
            data = read_gz_json(shiftchart_path(gid, raw_root))
            if not data:
                continue
            for s in data.get("data", []):
                rows.append(_flatten_shift(gid, season, s))

        out = clean_root / "shifts" / f"season={season}" / "data.parquet"
        counts[season] = write_parquet(rows, out)
    return counts
