"""Report-only scoring targets normalized to an 84-game regular season."""
from __future__ import annotations

from collections import defaultdict
from statistics import mean
from typing import Any


RANKS = ((1, "1st"), (5, "5th"), (10, "10th"), (25, "25th"), (50, "50th"))


def calculate_scoring_targets(con: Any) -> dict[str, Any]:
    """Average per-season leader ranks and position rates over regular seasons.

    Player totals are multiplied by 84 / the number of regular-season games in
    that season. Player missed games remain part of the observed season total.
    """
    rows = con.execute("""
        WITH schedule AS (
            SELECT season, COUNT(*) * 1.0 / COUNT(DISTINCT team_id) AS games
            FROM (
                SELECT season, game_id, home_team_id AS team_id FROM games WHERE game_type=2
                UNION ALL
                SELECT season, game_id, away_team_id AS team_id FROM games WHERE game_type=2
            ) team_games
            GROUP BY season
        )
        SELECT g.season, s.player_id,
            CASE WHEN UPPER(s.position)='D' THEN 'D' ELSE 'F' END AS position,
            SUM(COALESCE(s.goals,0)) AS goals,
            SUM(COALESCE(s.assists,0)) AS assists,
            SUM(COALESCE(s.plus_minus,0)) AS plus_minus,
            schedule.games AS season_games
        FROM player_game_stats s
        JOIN games g ON g.game_id=s.game_id AND g.game_type=2
        JOIN schedule ON schedule.season=g.season
        WHERE UPPER(s.position) IN ('C','L','R','F','D')
        GROUP BY g.season, s.player_id, position, schedule.games
        ORDER BY g.season, position, s.player_id
    """).fetchall()

    by_season_position: dict[tuple[str, str], list[tuple[float, float, float]]] = defaultdict(list)
    plus_minus_by_season: dict[str, list[float]] = defaultdict(list)
    seasons: set[str] = set()
    for season, _player_id, position, goals, assists, plus_minus, season_games in rows:
        season = str(season)
        seasons.add(season)
        scale = 84.0 / season_games
        by_season_position[(season, position)].append((goals * scale, assists * scale, plus_minus * scale))
        plus_minus_by_season[season].append(plus_minus * scale)

    targets: dict[str, Any] = {"seasons": sorted(seasons)}
    for position, label in (("F", "forward"), ("D", "defense")):
        for stat_index, stat_name in ((0, "goals_per_84"), (1, "assists_per_84")):
            values_by_rank: dict[str, list[float]] = defaultdict(list)
            for season in sorted(seasons):
                values = sorted((player[stat_index] for player in by_season_position.get((season, position), [])), reverse=True)
                for index, rank_name in RANKS:
                    if len(values) >= index:
                        values_by_rank[rank_name].append(values[index - 1])
            targets[f"{label}_{stat_name}"] = {
                rank_name: mean(values_by_rank[rank_name]) if values_by_rank[rank_name] else None
                for _, rank_name in RANKS
            }

    scorers_by_season: list[int] = []
    assists_per_goal: dict[str, list[float]] = {"F": [], "D": []}
    for season in sorted(seasons):
        forwards = by_season_position.get((season, "F"), [])
        defenders = by_season_position.get((season, "D"), [])
        scorers_by_season.append(sum(goals >= 50 for goals, _assists, _plus_minus in forwards))
        for position, players in (("F", forwards), ("D", defenders)):
            goals = sum(player[0] for player in players)
            assists = sum(player[1] for player in players)
            if goals > 0:
                assists_per_goal[position].append(assists / goals)
    plus_minus_ranks: dict[str, list[float]] = defaultdict(list)
    for season in sorted(seasons):
        values = sorted(plus_minus_by_season.get(season, []), reverse=True)
        for index, rank_name in ((1, "1st"), (10, "10th")):
            if len(values) >= index:
                plus_minus_ranks[rank_name].append(values[index - 1])
    targets["plus_minus_leaders_per_84"] = {
        rank: mean(plus_minus_ranks[rank]) if plus_minus_ranks[rank] else None
        for rank in ("1st", "10th")
    }
    targets["forward_50_goal_scorers"] = mean(scorers_by_season) if scorers_by_season else None
    targets["assists_per_goal"] = {
        position: mean(values) if values else None for position, values in assists_per_goal.items()
    }
    return targets
