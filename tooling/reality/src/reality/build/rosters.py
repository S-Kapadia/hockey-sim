"""rosters: one row per (team, season, player). Reads scrape's already-unified
derived/rosters/ output directly -- built from game rosterSpots for completed
seasons, from the live /v1/roster endpoint for the current season (2026-27) --
so this builder doesn't need to know which method produced which file.
"""
from __future__ import annotations

from pathlib import Path

from tqdm import tqdm

from .. import config
from ..raw_io import read_gz_json
from ..writer import write_parquet


def derived_roster_path(team: str, season_id: str, raw_root: Path) -> Path:
    return raw_root / "derived" / "rosters" / f"{team}_{season_id}.json.gz"


def build_rosters(raw_root: Path, clean_root: Path, seasons: list[str]) -> dict[str, int]:
    counts: dict[str, int] = {}
    for season in tqdm(seasons, desc="rosters"):
        season_id = config.nhl_season_id(season)
        rows = []
        for team in config.team_abbrevs_for_season(season):
            data = read_gz_json(derived_roster_path(team, season_id, raw_root))
            if not data:
                continue
            for p in data.get("players", []):
                rows.append({
                    "season": season,
                    "team": data.get("team", team),
                    "player_id": p.get("playerId"),
                    "first_name": p.get("firstName"),
                    "last_name": p.get("lastName"),
                    "position_code": p.get("positionCode"),
                    "sweater_number": p.get("sweaterNumber"),
                })

        out = clean_root / "rosters" / f"season={season}" / "data.parquet"
        counts[season] = write_parquet(rows, out)
    return counts
