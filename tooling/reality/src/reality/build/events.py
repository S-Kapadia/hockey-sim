"""plays/events: one row per play-by-play event, flattened across every
typeDescKey (shot-on-goal, missed-shot, blocked-shot, goal, faceoff, hit,
giveaway, takeaway, penalty, stoppage, period-start/-end, game-end, ...).

situationCode is 4 digits, verified against real penalty sequences:
[away goalie in net][away skaters][home skaters][home goalie in net].
"""
from __future__ import annotations

from pathlib import Path

from tqdm import tqdm

from .. import config
from ..raw_io import read_gz_json
from ..writer import write_parquet
from .games import discover_games


def pbp_path(game_id: int, raw_root: Path) -> Path:
    return raw_root / "nhl_web" / "pbp" / f"{game_id}.json.gz"


def _decode_situation(code: str | None) -> tuple[int | None, int | None, int | None, int | None]:
    if not code or len(code) != 4 or not code.isdigit():
        return (None, None, None, None)
    return (int(code[0]), int(code[1]), int(code[2]), int(code[3]))


def _flatten_play(game_id: int, season: str, p: dict) -> dict:
    details = p.get("details") or {}
    period = p.get("periodDescriptor") or {}
    away_goalie_in, away_skaters, home_skaters, home_goalie_in = _decode_situation(p.get("situationCode"))
    return {
        "game_id": game_id,
        "season": season,
        "event_id": p.get("eventId"),
        "sort_order": p.get("sortOrder"),
        "period": period.get("number"),
        "period_type": period.get("periodType"),
        "time_in_period": p.get("timeInPeriod"),
        "time_remaining": p.get("timeRemaining"),
        "situation_code": p.get("situationCode"),
        "away_goalie_in": away_goalie_in,
        "away_skaters": away_skaters,
        "home_skaters": home_skaters,
        "home_goalie_in": home_goalie_in,
        "home_defending_side": p.get("homeTeamDefendingSide"),
        "type_code": p.get("typeCode"),
        "type_desc_key": p.get("typeDescKey"),
        "zone_code": details.get("zoneCode"),
        "x_coord": details.get("xCoord"),
        "y_coord": details.get("yCoord"),
        "event_owner_team_id": details.get("eventOwnerTeamId"),
        "shot_type": details.get("shotType"),
        "shooting_player_id": details.get("shootingPlayerId"),
        "scoring_player_id": details.get("scoringPlayerId"),
        "goalie_in_net_id": details.get("goalieInNetId"),
        "assist1_player_id": details.get("assist1PlayerId"),
        "assist2_player_id": details.get("assist2PlayerId"),
        "blocking_player_id": details.get("blockingPlayerId"),
        "hitting_player_id": details.get("hittingPlayerId"),
        "hittee_player_id": details.get("hitteePlayerId"),
        "winning_player_id": details.get("winningPlayerId"),
        "losing_player_id": details.get("losingPlayerId"),
        "committed_by_player_id": details.get("committedByPlayerId"),
        "drawn_by_player_id": details.get("drawnByPlayerId"),
        "giveaway_takeaway_player_id": details.get("playerId"),
        "penalty_type_code": details.get("typeCode") if p.get("typeDescKey") == "penalty" else None,
        "penalty_desc_key": details.get("descKey"),
        "penalty_duration": details.get("duration"),
        "reason": details.get("reason"),
        "away_score": details.get("awayScore"),
        "home_score": details.get("homeScore"),
        "away_sog": details.get("awaySOG"),
        "home_sog": details.get("homeSOG"),
    }


def build_events(raw_root: Path, clean_root: Path, seasons: list[str]) -> dict[str, int]:
    counts: dict[str, int] = {}
    for season in tqdm(seasons, desc="events"):
        games_by_id = discover_games(raw_root, season)
        rows = []
        for gid in sorted(games_by_id):
            pbp = read_gz_json(pbp_path(gid, raw_root))
            if not pbp:
                continue
            for p in pbp.get("plays", []):
                rows.append(_flatten_play(gid, season, p))

        out = clean_root / "events" / f"season={season}" / "data.parquet"
        counts[season] = write_parquet(rows, out)
    return counts
