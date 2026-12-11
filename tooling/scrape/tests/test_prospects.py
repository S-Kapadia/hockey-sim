from scrape.sources.prospects import is_empty_prospects, utah_prospect_fallback

from conftest import load_sample


def test_real_uta_prospects_sample_is_empty():
    data = load_sample("nhl_web", "prospects_UTA_EMPTY_surprise.json")
    assert is_empty_prospects(data) is True


def test_real_ari_prospects_sample_is_also_empty():
    data = load_sample("nhl_web", "prospects_ARI_ALSO_EMPTY.json")
    assert is_empty_prospects(data) is True


def test_real_tor_prospects_sample_is_not_empty():
    data = load_sample("nhl_web", "prospects_TOR.json")
    assert is_empty_prospects(data) is False


def test_is_empty_prospects_handles_none():
    assert is_empty_prospects(None) is True


def test_utah_fallback_excludes_players_who_dressed():
    linked_picks_by_year = {
        2022: [
            {"teamAbbrev": "ARI", "overallPick": 5, "playerId": 111, "draftYear": 2022},
            {"teamAbbrev": "ARI", "overallPick": 40, "playerId": 222, "draftYear": 2022},
        ],
        2024: [
            {"teamAbbrev": "UTA", "overallPick": 10, "playerId": None, "draftYear": 2024},  # not in NHL yet, no landing
            {"teamAbbrev": "BOS", "overallPick": 11, "playerId": 333, "draftYear": 2024},  # different team, excluded
        ],
    }
    dressed_player_ids = {111}  # player 111 has an NHL rosterSpots appearance -> not a prospect anymore
    fallback = utah_prospect_fallback(linked_picks_by_year, dressed_player_ids)
    overall_picks = {p["overallPick"] for p in fallback}
    assert overall_picks == {40, 10}  # 5 excluded (dressed), 11 excluded (not ARI/UTA)
