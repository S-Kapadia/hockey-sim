from reality.build.games import build_games, discover_games, schedule_path

from conftest import write_gz_json


def _game(gid, game_type=2):
    return {
        "id": gid, "gameType": game_type, "gameDate": "2023-10-11",
        "venue": {"default": "Scotiabank Arena"},
        "awayTeam": {"id": 8, "abbrev": "MTL", "score": 5},
        "homeTeam": {"id": 10, "abbrev": "TOR", "score": 6},
        "gameState": "OFF",
        "gameOutcome": {"lastPeriodType": "SO"},
    }


def test_discover_games_dedupes_across_both_teams_schedules(raw_root, monkeypatch):
    import reality.config as config
    monkeypatch.setattr(config, "team_abbrevs_for_season", lambda season: ["TOR", "MTL"])

    write_gz_json(schedule_path("TOR", "20232024", raw_root), {"games": [_game(1)]})
    write_gz_json(schedule_path("MTL", "20232024", raw_root), {"games": [_game(1)]})

    games = discover_games(raw_root, "2023-24")
    assert list(games.keys()) == [1]


def test_discover_games_excludes_preseason(raw_root, monkeypatch):
    import reality.config as config
    monkeypatch.setattr(config, "team_abbrevs_for_season", lambda season: ["TOR"])

    write_gz_json(schedule_path("TOR", "20232024", raw_root), {
        "games": [_game(1, game_type=1), _game(2, game_type=2), _game(3, game_type=3)]
    })

    games = discover_games(raw_root, "2023-24")
    assert set(games.keys()) == {2, 3}


def test_build_games_writes_expected_row_shape(raw_root, clean_root, monkeypatch):
    import reality.config as config
    monkeypatch.setattr(config, "team_abbrevs_for_season", lambda season: ["TOR"])

    write_gz_json(schedule_path("TOR", "20232024", raw_root), {"games": [_game(1)]})
    counts = build_games(raw_root, clean_root, ["2023-24"])
    assert counts == {"2023-24": 1}

    import duckdb
    out = clean_root / "games" / "season=2023-24" / "data.parquet"
    row = duckdb.connect().execute(f"SELECT * FROM read_parquet('{out.as_posix()}')").fetchone()
    cols = [d[0] for d in duckdb.connect().execute(f"SELECT * FROM read_parquet('{out.as_posix()}')").description]
    data = dict(zip(cols, row))
    assert data["game_id"] == 1
    assert data["away_team_abbrev"] == "MTL"
    assert data["home_team_abbrev"] == "TOR"
    assert data["home_score"] == 6
    assert data["last_period_type"] == "SO"
