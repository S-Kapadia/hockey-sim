"""No network, no real data -- synthetic events/games tables matching the Reality
DB's clean-table schema, just enough columns for build_state_views()."""
from __future__ import annotations

import duckdb

from fits.base_rates import (
    SEASONS, build_state_views, create_deduped_regular_shifts,
    create_regular_season_games, create_regular_season_view,
)

HOME, AWAY = 1, 2


def _con_with_game(events: list[dict]) -> duckdb.DuckDBPyConnection:
    con = duckdb.connect(":memory:")
    con.execute(
        "CREATE TABLE games (game_id BIGINT, season VARCHAR, game_type BIGINT, "
        "home_team_id BIGINT, away_team_id BIGINT)"
    )
    con.execute(
        "INSERT INTO games VALUES (9999, ?, 2, ?, ?)", [SEASONS[0], HOME, AWAY]
    )
    con.execute("""
        CREATE TABLE events (
            game_id BIGINT, season VARCHAR, period BIGINT, period_type VARCHAR, time_in_period VARCHAR,
            sort_order BIGINT, type_desc_key VARCHAR, event_owner_team_id BIGINT,
            home_skaters BIGINT, away_skaters BIGINT, home_goalie_in BIGINT, away_goalie_in BIGINT,
            penalty_type_code VARCHAR, penalty_desc_key VARCHAR
        )
    """)
    for i, e in enumerate(events):
        con.execute(
            "INSERT INTO events VALUES (9999, ?, ?, 'REG', ?, ?, ?, ?, ?, ?, 1, 1, ?, ?)",
            [SEASONS[0], e["period"], e["time"], i, e["type_desc_key"], e["owner"],
             e.get("home_skaters", 5), e.get("away_skaters", 5), e.get("penalty_type_code"), e.get("penalty_desc_key")],
        )
    return con


def test_goal_event_uses_score_before_itself_not_after():
    """Away team scores the game's first goal while the score is 0-0. The goal
    event itself must be classified 'tied' (the state it was scored INTO), not
    'leading' (the state it produced)."""
    con = _con_with_game([
        {"period": 1, "time": "00:10", "type_desc_key": "faceoff", "owner": HOME},
        {"period": 1, "time": "05:00", "type_desc_key": "goal", "owner": AWAY},
        {"period": 1, "time": "10:00", "type_desc_key": "shot-on-goal", "owner": HOME},
    ])
    build_state_views(con)

    goal_score_state = con.execute(
        "SELECT score_state FROM team_ev_state WHERE type_desc_key = 'goal'"
    ).fetchone()[0]
    assert goal_score_state == "tied"

    # the home shot after the goal happened should see the score the goal left
    # behind -- home is now down 0-1, so home's own shot attempt is 'trailing'.
    shot_score_state = con.execute(
        "SELECT score_state FROM team_ev_state WHERE type_desc_key = 'shot-on-goal'"
    ).fetchone()[0]
    assert shot_score_state == "trailing"


def test_pp_conversion_uses_pp_goals_over_netted_opportunities():
    from fits.base_rates import penalties

    events = [
        {"period": 1, "time": f"00:{second:02d}", "type_desc_key": "penalty", "owner": HOME,
         "penalty_type_code": "MIN", "penalty_desc_key": "tripping"}
        for second in range(1, 101)
    ]
    events.append({"period": 1, "time": "01:41", "type_desc_key": "goal", "owner": AWAY,
                   "home_skaters": 4, "away_skaters": 5})
    con = _con_with_game(events)
    build_state_views(con)

    result = penalties(con)

    assert result["pp_conversion_rate"]["all"]["central"] == 0.01


def test_production_concentration_normalizes_player_totals_to_84_games():
    from fits.base_rates import production_concentration_targets

    con = duckdb.connect(":memory:")
    con.execute("CREATE TABLE player_game_stats (season VARCHAR, game_id BIGINT, team_id BIGINT, player_id BIGINT, points BIGINT)")
    # 42 league games imply a ceil(40*42/82)=21 GP minimum. The 51st player
    # has a huge one-game total and must not outrank the 42-GP leaders.
    rows = [
        (SEASONS[0], game_index + 1, player_id % 2, player_id,
         100 - player_id + 1 if game_index == 0 else 0)
        for player_id in range(1, 51)
        for game_index in range(42)
    ]
    rows.append((SEASONS[0], 1, 1, 51, 99))
    con.executemany("INSERT INTO player_game_stats VALUES (?, ?, ?, ?, ?)", rows)
    result = production_concentration_targets(con)

    season = result["per_season"][0]
    assert season["points_per_84_games"]["1st"] == 200.0
    assert season["points_per_84_games"]["10th"] == 182.0
    assert season["points_per_84_games"]["25th"] == 152.0
    assert season["points_per_84_games"]["50th"] == 102.0
    assert season["players_100_plus_per_84_games"] == 50


def test_full_season_check_targets_cover_physical_and_home_ice_metrics():
    from fits.base_rates import full_season_check_targets

    con = duckdb.connect(":memory:")
    season = SEASONS[0]
    con.execute("CREATE TABLE games (game_id BIGINT, season VARCHAR, game_type BIGINT, home_team_id BIGINT, away_team_id BIGINT, home_score BIGINT, away_score BIGINT)")
    con.execute("CREATE TABLE events (game_id BIGINT, event_owner_team_id BIGINT, type_desc_key VARCHAR, period_type VARCHAR)")
    con.execute("""CREATE TABLE player_game_stats (
        season VARCHAR, game_id BIGINT, team_id BIGINT, player_id BIGINT, position VARCHAR,
        goals BIGINT, assists BIGINT, points BIGINT, sog BIGINT, hits BIGINT, pim BIGINT)""")
    for game_id in range(1, 43):
        con.execute("INSERT INTO games VALUES (?, ?, 2, 1, 2, ?, ?)", [game_id, season, 2 if game_id <= 30 else 1, 1 if game_id <= 30 else 2])
        con.executemany("INSERT INTO events VALUES (?, ?, ?, 'REG')", [
            (game_id, 1, "shot-on-goal"), (game_id, 1, "shot-on-goal"),
            (game_id, 2, "shot-on-goal"), (game_id, 1, "goal"), (game_id, 2, "goal")])
        con.executemany("INSERT INTO player_game_stats VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", [
            (season, game_id, player_id % 2 + 1, player_id, "C" if player_id <= 50 else "D",
             1 if player_id == 1 and game_id <= 21 else 0, 1 if player_id == 2 and game_id <= 21 else 0,
             2 if player_id == 1 and game_id <= 21 else 0, 2, player_id, player_id // 2)
            for player_id in range(1, 56)])

    result = full_season_check_targets(con, {"fights_per_game_league_wide": {"all": {"central": 0.2}}}, {})

    assert result["forward_shots_by_rank"]["rank_targets"]["1"]["central"] == 168.0
    assert result["forward_assists_by_rank"]["rank_targets"]["1"]["central"] == 42.0
    assert result["hits_by_rank"]["rank_targets"]["1"]["central"] == 4620.0
    assert result["fights_per_game"]["central"] == 0.2
    assert result["home_ice"]["home_win_percentage"]["central"] == round(30 / 42, 5)
    assert result["home_ice"]["home_shot_share"]["central"] == round(3 / 5, 5)
    assert result["home_ice"]["home_goal_share"]["central"] == 0.5


def test_production_fit_excludes_playoff_game_rows():
    from fits.base_rates import production_concentration_targets

    con = duckdb.connect(":memory:")
    con.execute("CREATE TABLE games (game_id BIGINT, season VARCHAR, game_type BIGINT)")
    con.execute("INSERT INTO games VALUES (1, ?, 2), (2, ?, 3)", [SEASONS[0], SEASONS[0]])
    create_regular_season_games(con)
    con.execute("CREATE TABLE raw_player_game_stats (game_id BIGINT, season VARCHAR, team_id BIGINT, player_id BIGINT, points BIGINT)")
    rows = [(1, SEASONS[0], player_id % 2, player_id, 101 - player_id) for player_id in range(1, 51)]
    rows.append((2, SEASONS[0], 0, 1, 99))
    con.executemany("INSERT INTO raw_player_game_stats VALUES (?, ?, ?, ?, ?)", rows)
    create_regular_season_view(con, "player_game_stats", "raw_player_game_stats")

    result = production_concentration_targets(con)

    assert result["per_season"][0]["points_per_84_games"]["1st"] == 8400.0
    assert result["per_season"][0]["players_100_plus_per_84_games"] == 50


def test_regular_shift_cache_filters_playoffs_and_deduplicates_once():
    con = duckdb.connect(":memory:")
    con.execute("CREATE TABLE games (game_id BIGINT, season VARCHAR, game_type BIGINT)")
    con.execute("INSERT INTO games VALUES (1, ?, 2), (2, ?, 3)", [SEASONS[0], SEASONS[0]])
    create_regular_season_games(con)
    con.execute("""
        CREATE TABLE raw_shifts (
            game_id BIGINT, season VARCHAR, type_code BIGINT, player_id BIGINT,
            period BIGINT, start_time VARCHAR, end_time VARCHAR, shift_id BIGINT, duration VARCHAR
        )
    """)
    con.executemany("INSERT INTO raw_shifts VALUES (?,?,?,?,?,?,?,?,?)", [
        (1, SEASONS[0], 517, 10, 1, "00:10", "00:40", 1, "00:30"),
        (1, SEASONS[0], 517, 10, 1, "00:10", "00:40", 2, "00:30"),
        (2, SEASONS[0], 517, 10, 1, "00:10", "00:40", 3, "00:30"),
        (1, SEASONS[0], 505, 10, 1, "00:10", "00:10", 4, "00:00"),
    ])

    create_deduped_regular_shifts(con, "raw_shifts")

    rows = con.execute("SELECT shift_id FROM regular_shifts_dedup").fetchall()
    assert rows == [(1,)]


def test_toi_interval_after_a_goal_reflects_the_new_score():
    """The TOI interval that runs *from* the goal event *to* the next event
    belongs to the post-goal score -- unlike the goal event's own classification,
    which is pre-goal (see test above)."""
    con = _con_with_game([
        {"period": 1, "time": "00:10", "type_desc_key": "faceoff", "owner": HOME},
        {"period": 1, "time": "05:00", "type_desc_key": "goal", "owner": AWAY},
        {"period": 1, "time": "10:00", "type_desc_key": "shot-on-goal", "owner": HOME},
    ])
    build_state_views(con)

    # faceoff (00:10) -> goal (05:00) is a 290s interval, still 0-0 at its start.
    # goal (05:00) -> shot (10:00) is a 300s interval, now 0-1 (home trailing).
    rows = dict(con.execute(
        "SELECT dt, score_state FROM toi_state WHERE team_id = ? AND period = 1", [HOME]
    ).fetchall())
    assert rows[290] == "tied"
    assert rows[300] == "trailing"
