from reality.build.events import _decode_situation, _flatten_play, build_events

from conftest import write_gz_json


def test_decode_situation_normal():
    # Verified against a real penalty sequence: home team penalized drops the
    # third digit (home skaters) from 5 to 4 -- digit order is
    # [away goalie][away skaters][home skaters][home goalie].
    assert _decode_situation("1551") == (1, 5, 5, 1)
    assert _decode_situation("1541") == (1, 5, 4, 1)


def test_decode_situation_missing_or_malformed():
    assert _decode_situation(None) == (None, None, None, None)
    assert _decode_situation("") == (None, None, None, None)
    assert _decode_situation("abcd") == (None, None, None, None)


def test_flatten_goal_play():
    play = {
        "eventId": 154, "sortOrder": 151, "situationCode": "1551",
        "homeTeamDefendingSide": "left", "typeCode": 505, "typeDescKey": "goal",
        "periodDescriptor": {"number": 1, "periodType": "REG"},
        "timeInPeriod": "09:48", "timeRemaining": "10:12",
        "details": {
            "xCoord": 50, "yCoord": -16, "zoneCode": "O", "shotType": "slap",
            "scoringPlayerId": 8476453, "assist1PlayerId": 8475167, "assist2PlayerId": 8478010,
            "eventOwnerTeamId": 14, "goalieInNetId": 8477424, "awayScore": 0, "homeScore": 1,
        },
    }
    row = _flatten_play(2023020001, "2023-24", play)
    assert row["game_id"] == 2023020001
    assert row["type_desc_key"] == "goal"
    assert row["scoring_player_id"] == 8476453
    assert row["assist1_player_id"] == 8475167
    assert row["home_score"] == 1
    assert row["away_skaters"] == 5 and row["home_skaters"] == 5


def test_flatten_penalty_play_scopes_penalty_type_code():
    play = {
        "eventId": 297, "sortOrder": 182, "situationCode": "1551",
        "typeCode": 509, "typeDescKey": "penalty",
        "periodDescriptor": {"number": 1, "periodType": "REG"},
        "timeInPeriod": "12:05", "timeRemaining": "07:55",
        "details": {
            "typeCode": "MIN", "descKey": "high-sticking", "duration": 2,
            "committedByPlayerId": 8480246, "drawnByPlayerId": 8481704, "eventOwnerTeamId": 14,
        },
    }
    row = _flatten_play(2023020001, "2023-24", play)
    assert row["type_code"] == 509  # play-level numeric code, not confused with...
    assert row["penalty_type_code"] == "MIN"  # ...the penalty's own string code
    assert row["penalty_duration"] == 2
    assert row["committed_by_player_id"] == 8480246


def test_build_events_reads_only_games_discovered_from_schedule(raw_root, clean_root, monkeypatch):
    import reality.config as config
    from reality.build.games import schedule_path

    monkeypatch.setattr(config, "team_abbrevs_for_season", lambda season: ["TOR"])

    write_gz_json(schedule_path("TOR", "20232024", raw_root), {
        "games": [{"id": 1, "gameType": 2, "awayTeam": {"abbrev": "TOR"}, "homeTeam": {"abbrev": "BOS"}}]
    })
    write_gz_json(raw_root / "nhl_web" / "pbp" / "1.json.gz", {
        "plays": [
            {"eventId": 1, "typeDescKey": "faceoff", "situationCode": "1551",
             "periodDescriptor": {"number": 1}, "details": {}},
            {"eventId": 2, "typeDescKey": "goal", "situationCode": "1551",
             "periodDescriptor": {"number": 1}, "details": {"homeScore": 1, "awayScore": 0}},
        ]
    })

    counts = build_events(raw_root, clean_root, ["2023-24"])
    assert counts == {"2023-24": 2}
