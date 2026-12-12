from scrape.sources.rosters import (
    build_team_season_roster,
    dressed_players_from_rosterspots,
    roster_from_endpoint,
    team_id_for_game,
    union_with_roster_endpoint,
)

from conftest import load_sample


def _game(home_abbrev, home_id, away_abbrev, away_id, game_id=2023020001, game_type=2):
    return {
        "id": game_id,
        "gameType": game_type,
        "homeTeam": {"abbrev": home_abbrev, "id": home_id},
        "awayTeam": {"abbrev": away_abbrev, "id": away_id},
    }


def test_team_id_for_game_matches_home_or_away():
    g = _game("TBL", 14, "NSH", 18)
    assert team_id_for_game(g, "TBL") == 14
    assert team_id_for_game(g, "NSH") == 18
    assert team_id_for_game(g, "BOS") is None


def test_dressed_players_from_real_pbp_sample_filters_by_team():
    pbp = load_sample("nhl_web", "pbp_2023020001.json")
    nsh_players = dressed_players_from_rosterspots(pbp, team_id=18)
    tbl_players = dressed_players_from_rosterspots(pbp, team_id=14)
    # sample is trimmed to 6 rosterSpots: 5 NSH (id 18), 1 TBL (id 14)
    assert len(nsh_players) == 5
    assert len(tbl_players) == 1
    assert 8474151 in nsh_players  # McDonagh, confirmed NSH in the real sample
    sample_player = nsh_players[8474151]
    assert sample_player["positionCode"] == "D"
    assert sample_player["firstName"] == "Ryan"


def test_build_team_season_roster_only_counts_regular_and_playoff_games():
    pbp = load_sample("nhl_web", "pbp_2023020001.json")
    preseason_game = _game("TBL", 14, "NSH", 18, game_id=1, game_type=1)
    regular_game = _game("TBL", 14, "NSH", 18, game_id=2023020001, game_type=2)
    roster = build_team_season_roster(
        "NSH", [preseason_game, regular_game], pbp_by_game_id={2023020001: pbp, 1: pbp}
    )
    assert len(roster) == 5  # only the regular-season game counted, even though both had pbp


def test_build_team_season_roster_skips_games_without_pbp():
    missing_game = _game("TBL", 14, "NSH", 18, game_id=999, game_type=2)
    roster = build_team_season_roster("NSH", [missing_game], pbp_by_game_id={})
    assert roster == {}


def test_union_with_roster_endpoint_adds_ids_not_in_dressed_set():
    dressed = {1: {"playerId": 1}, 2: {"playerId": 2}}
    roster_endpoint = {
        "forwards": [{"id": 2}, {"id": 3}],
        "defensemen": [{"id": 4}],
        "goalies": [],
    }
    assert union_with_roster_endpoint(dressed, roster_endpoint) == {1, 2, 3, 4}


def test_union_with_roster_endpoint_handles_empty_endpoint():
    dressed = {1: {"playerId": 1}}
    assert union_with_roster_endpoint(dressed, None) == {1}
    assert union_with_roster_endpoint(dressed, {"forwards": [], "defensemen": [], "goalies": []}) == {1}


def test_roster_from_endpoint_uses_real_sample():
    """Current-season rosters come from /v1/roster directly (no game data) --
    verify the conversion against the real, committed roster response."""
    data = load_sample("nhl_web", "roster_TOR_20232024.json")
    roster = roster_from_endpoint(data)
    assert len(roster) == sum(len(data[g]) for g in ("forwards", "defensemen", "goalies"))
    first_forward = data["forwards"][0]
    converted = roster[first_forward["id"]]
    assert converted["playerId"] == first_forward["id"]
    assert converted["firstName"] == first_forward["firstName"]["default"]
    assert converted["lastName"] == first_forward["lastName"]["default"]
    assert converted["positionCode"] == first_forward["positionCode"]


def test_roster_from_endpoint_handles_empty_groups():
    assert roster_from_endpoint({"forwards": [], "defensemen": [], "goalies": []}) == {}
