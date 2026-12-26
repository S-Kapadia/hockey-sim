import duckdb

from reality.scoring_targets import calculate_scoring_targets


def test_scoring_targets_use_regular_season_and_normalize_to_84_games():
    con = duckdb.connect(":memory:")
    con.execute("CREATE TABLE games(game_id INTEGER, season VARCHAR, game_type INTEGER, home_team_id INTEGER, away_team_id INTEGER)")
    con.execute("CREATE TABLE player_game_stats(game_id INTEGER, player_id INTEGER, position VARCHAR, goals INTEGER, assists INTEGER, plus_minus INTEGER)")
    con.executemany("INSERT INTO games VALUES (?, ?, ?, ?, ?)", [
        (1, "2023-24", 2, 1, 2), (2, "2023-24", 2, 1, 2), (3, "2023-24", 3, 1, 2),
    ])
    con.executemany("INSERT INTO player_game_stats VALUES (?, ?, ?, ?, ?, ?)", [
        (1, 10, "C", 1, 2, 10), (2, 10, "C", 1, 2, 10),
        (1, 11, "L", 0, 1, 1), (2, 11, "L", 0, 1, 1),
        (1, 20, "D", 1, 2, 0), (2, 20, "D", 0, 0, 0),
        *((game, player, "C", 0, 0, 0) for game in (1, 2) for player in range(21, 29)),
        (3, 10, "C", 100, 100, 100),
    ])

    targets = calculate_scoring_targets(con)

    assert targets["seasons"] == ["2023-24"]
    assert targets["forward_goals_per_84"]["1st"] == 84.0
    assert targets["forward_assists_per_84"]["1st"] == 168.0
    assert targets["forward_50_goal_scorers"] == 1
    assert targets["assists_per_goal"] == {"F": 3.0, "D": 2.0}
    assert targets["defense_goals_per_84"]["1st"] == 42.0
    assert targets["plus_minus_leaders_per_84"] == {"1st": 840.0, "10th": 0.0}
    con.close()
