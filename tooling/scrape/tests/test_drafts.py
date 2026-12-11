from scrape.sources.drafts import build_draft_key_index, link_picks

from conftest import load_sample


def test_build_draft_key_index_from_landing_pages():
    landings = {
        8478402: {"draftDetails": {"year": 2015, "teamAbbrev": "EDM", "round": 1, "pickInRound": 1, "overallPick": 1}},
        8479343: {"draftDetails": {"year": 2016, "teamAbbrev": "ARI", "round": 1, "pickInRound": 7, "overallPick": 7}},
        9999999: {"draftDetails": None},  # some landing pages have no draft (e.g. undrafted free agents)
    }
    index = build_draft_key_index(landings)
    assert index[(2015, 1)] == 8478402
    assert index[(2016, 7)] == 8479343
    assert len(index) == 2


def test_link_picks_matches_real_sample_against_known_player():
    data = load_sample("nhl_web", "draft_2023_all.json")
    bedard_pick = next(p for p in data["picks"] if p["overallPick"] == 1)
    assert bedard_pick["firstName"]["default"] == "Connor"
    assert bedard_pick["lastName"]["default"] == "Bedard"

    index = {(2023, 1): 8484144}  # Bedard's real NHL playerId
    linked = link_picks(2023, [bedard_pick], index)
    assert linked[0]["playerId"] == 8484144
    assert linked[0]["draftYear"] == 2023


def test_link_picks_leaves_unmatched_picks_as_none():
    data = load_sample("nhl_web", "draft_2023_all.json")
    picks = data["picks"]
    linked = link_picks(2023, picks, draft_key_index={})  # no players fetched at all
    assert all(p["playerId"] is None for p in linked)
    assert len(linked) == len(picks)
