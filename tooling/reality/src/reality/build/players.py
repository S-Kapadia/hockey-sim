"""players: one row per player we ever fetched a landing page for (every
cached nhl_web/player/*.json.gz -- covers rostered players, prospects, and
anyone picked up only via draft-pick linking)."""
from __future__ import annotations

from pathlib import Path

from tqdm import tqdm

from ..raw_io import read_gz_json
from ..writer import write_parquet


def _default(field) -> str | None:
    return field.get("default") if isinstance(field, dict) else field


def _flatten_player(p: dict) -> dict:
    draft = p.get("draftDetails") or {}
    return {
        "player_id": p.get("playerId"),
        "first_name": _default(p.get("firstName")),
        "last_name": _default(p.get("lastName")),
        "is_active": p.get("isActive"),
        "current_team_id": p.get("currentTeamId"),
        "current_team_abbrev": p.get("currentTeamAbbrev"),
        "sweater_number": p.get("sweaterNumber"),
        "position": p.get("position"),
        "height_in_inches": p.get("heightInInches"),
        "height_in_centimeters": p.get("heightInCentimeters"),
        "weight_in_pounds": p.get("weightInPounds"),
        "weight_in_kilograms": p.get("weightInKilograms"),
        "birth_date": p.get("birthDate"),
        "birth_city": _default(p.get("birthCity")),
        "birth_state_province": _default(p.get("birthStateProvince")),
        "birth_country": p.get("birthCountry"),
        "shoots_catches": p.get("shootsCatches"),
        "draft_year": draft.get("year"),
        "draft_team_abbrev": draft.get("teamAbbrev"),
        "draft_round": draft.get("round"),
        "draft_pick_in_round": draft.get("pickInRound"),
        "draft_overall_pick": draft.get("overallPick"),
    }


def build_players(raw_root: Path, clean_root: Path) -> int:
    player_dir = raw_root / "nhl_web" / "player"
    rows = []
    files = sorted(player_dir.glob("*.json.gz")) if player_dir.exists() else []
    for f in tqdm(files, desc="players"):
        data = read_gz_json(f)
        if data:
            rows.append(_flatten_player(data))

    out = clean_root / "players" / "data.parquet"
    return write_parquet(rows, out)
