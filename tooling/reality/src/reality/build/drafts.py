"""draft_picks: one row per draft pick, linked to a player_id via each
player's landing-page draftDetails, joined on (year, overallPick) -- the
draft-picks endpoint itself has no NHL playerId (ENDPOINTS.md). Picks with no
matching landing page are left with player_id = NULL: the player never
reached the NHL, a real outcome, not a data gap.
"""
from __future__ import annotations

from pathlib import Path

from tqdm import tqdm

from ..raw_io import read_gz_json
from ..writer import write_parquet


def draft_path(year: int, raw_root: Path) -> Path:
    return raw_root / "nhl_web" / "draft" / f"{year}.json.gz"


def _default(field) -> str | None:
    """firstName/lastName on a draft pick are localized {"default": "..."} dicts
    (confirmed live, e.g. Bedard's 2023 pick), same shape as a player landing
    page's name fields -- unwrap them instead of storing the raw dict."""
    return field.get("default") if isinstance(field, dict) else field


def _build_draft_index(raw_root: Path) -> dict[tuple[int, int], int]:
    """(draft_year, overall_pick) -> player_id, from every cached player's draftDetails."""
    index: dict[tuple[int, int], int] = {}
    player_dir = raw_root / "nhl_web" / "player"
    for f in player_dir.glob("*.json.gz") if player_dir.exists() else []:
        data = read_gz_json(f)
        if not data:
            continue
        draft = data.get("draftDetails")
        if draft and draft.get("year") is not None and draft.get("overallPick") is not None:
            index[(draft["year"], draft["overallPick"])] = data.get("playerId")
    return index


def build_draft_picks(raw_root: Path, clean_root: Path, draft_years: list[int]) -> int:
    draft_index = _build_draft_index(raw_root)

    rows = []
    for year in tqdm(draft_years, desc="draft_picks"):
        data = read_gz_json(draft_path(year, raw_root))
        if not data:
            continue
        for pick in data.get("picks", []):
            overall = pick.get("overallPick")
            rows.append({
                "draft_year": year,
                "round": pick.get("round"),
                "pick_in_round": pick.get("pickInRound"),
                "overall_pick": overall,
                "team_id": pick.get("teamId"),
                "team_abbrev": pick.get("teamAbbrev"),
                "first_name": _default(pick.get("firstName")),
                "last_name": _default(pick.get("lastName")),
                "position_code": pick.get("positionCode"),
                "country_code": pick.get("countryCode"),
                "height": pick.get("height"),
                "weight": pick.get("weight"),
                "amateur_league": pick.get("amateurLeague"),
                "amateur_club_name": pick.get("amateurClubName"),
                "player_id": draft_index.get((year, overall)),
            })

    out = clean_root / "draft_picks" / "data.parquet"
    return write_parquet(rows, out)
