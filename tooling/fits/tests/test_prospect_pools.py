import duckdb

from fits.prospect_pools import _dedupe_key, dressed_and_rostered_ids, draft_pick_candidates


def test_dedupe_key_prefers_player_id_over_name():
    with_id = {"player_id": "123", "first_name": "A", "last_name": "B"}
    without_id = {"player_id": None, "first_name": "Connor", "last_name": "McDavid"}
    assert _dedupe_key(with_id) == ("id", "123")
    assert _dedupe_key(without_id) == ("name", "connor", "mcdavid")


def test_dedupe_key_name_fallback_is_case_insensitive():
    a = {"player_id": None, "first_name": "connor", "last_name": "MCDAVID"}
    b = {"player_id": None, "first_name": "Connor", "last_name": "McDavid"}
    assert _dedupe_key(a) == _dedupe_key(b)


def _con() -> duckdb.DuckDBPyConnection:
    con = duckdb.connect(":memory:")
    con.execute("CREATE TABLE draft_picks (draft_year BIGINT, round BIGINT, overall_pick BIGINT, "
                "team_abbrev VARCHAR, first_name VARCHAR, last_name VARCHAR, position_code VARCHAR, "
                "country_code VARCHAR, player_id BIGINT)")
    con.execute("CREATE TABLE player_game_stats (player_id BIGINT)")
    con.execute("CREATE TABLE goalie_game_stats (player_id BIGINT)")
    con.execute("CREATE TABLE rosters (season VARCHAR, player_id BIGINT)")
    return con


def test_draft_pick_candidates_excludes_dressed_and_rostered_players():
    con = _con()
    con.execute("INSERT INTO draft_picks VALUES (2024, 1, 1, 'ARI', 'Still', 'Prospect', 'C', 'CAN', 111)")
    con.execute("INSERT INTO draft_picks VALUES (2024, 1, 2, 'BOS', 'Already', 'Dressed', 'D', 'USA', 222)")
    con.execute("INSERT INTO draft_picks VALUES (2024, 1, 3, 'TOR', 'On', 'CurrentRoster', 'C', 'CAN', 333)")
    con.execute("INSERT INTO player_game_stats VALUES (222)")
    con.execute("INSERT INTO rosters VALUES ('2026-27', 333)")

    excluded = dressed_and_rostered_ids(con)
    assert excluded == {"222", "333"}

    candidates = draft_pick_candidates(con, excluded)
    player_ids = {c["player_id"] for c in candidates}
    assert player_ids == {"111"}


def test_draft_pick_candidates_maps_ari_picks_to_uta():
    con = _con()
    con.execute("INSERT INTO draft_picks VALUES (2023, 2, 40, 'ARI', 'Arizona', 'Pick', 'C', 'CAN', NULL)")
    candidates = draft_pick_candidates(con, excluded_ids=set())
    assert candidates[0]["team"] == "UTA"


def test_draft_pick_candidates_keeps_unlinked_picks_with_null_player_id():
    con = _con()
    con.execute("INSERT INTO draft_picks VALUES (2024, 7, 200, 'BOS', 'Never', 'Signed', 'G', 'SWE', NULL)")
    candidates = draft_pick_candidates(con, excluded_ids=set())
    assert len(candidates) == 1
    assert candidates[0]["player_id"] is None
    assert candidates[0]["source"] == "draft_pick"
