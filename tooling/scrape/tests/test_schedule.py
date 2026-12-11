from scrape.sources.schedule import dedup_games

from conftest import load_sample


def test_dedup_games_merges_shared_ids():
    team_a_games = [{"id": 1, "gameType": 2}, {"id": 2, "gameType": 2}]
    team_b_games = [{"id": 2, "gameType": 2}, {"id": 3, "gameType": 3}]  # id 2 shared (both teams played each other)
    merged = dedup_games({"A": team_a_games, "B": team_b_games})
    assert set(merged.keys()) == {1, 2, 3}
    assert len(merged) == 3  # not 4 -- the shared game wasn't double-counted


def test_dedup_games_empty_input():
    assert dedup_games({}) == {}


def test_real_sample_schedule_has_expected_gametypes():
    data = load_sample("nhl_web", "schedule_TOR_20232024.json")
    games = data["games"]
    # the committed sample is trimmed to 2 games per gameType (1=preseason, 2=regular, 3=playoffs)
    by_type = {}
    for g in games:
        by_type.setdefault(g["gameType"], 0)
        by_type[g["gameType"]] += 1
    assert by_type == {1: 2, 2: 2, 3: 2}


def test_real_sample_games_have_both_teams():
    data = load_sample("nhl_web", "schedule_TOR_20232024.json")
    for g in data["games"]:
        assert "abbrev" in g["homeTeam"]
        assert "abbrev" in g["awayTeam"]
        assert "id" in g["homeTeam"]
        assert "id" in g["awayTeam"]
