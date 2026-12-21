"""No network, no real data -- synthetic events/games tables matching the Reality
DB's clean-table schema, just enough columns for build_state_views()."""
from __future__ import annotations

import duckdb

from fits.base_rates import SEASONS, build_state_views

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
