import duckdb

from fits.prospect_pools import (
    _apply_pool_rules,
    _dedupe_key,
    _rebalance_goalies,
    draft_pick_candidates,
    dressed_and_rostered_ids,
)


def test_rebalance_goalies_caps_and_transfers_surplus_without_losing_players():
    pools = {
        "AAA": [{"position": "G", "id": i} for i in range(8)],
        "BBB": [{"position": "G", "id": 10}],
        "CCC": [{"position": "G", "id": 20 + i} for i in range(3)],
    }
    balanced = _rebalance_goalies(pools)
    counts = {team: sum(p["position"] == "G" for p in entries) for team, entries in balanced.items()}
    assert all(2 <= n <= 5 for n in counts.values())
    assert sum(counts.values()) == 12
    assert len({p["id"] for entries in balanced.values() for p in entries}) == 12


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
                "country_code VARCHAR, player_id BIGINT, amateur_league VARCHAR)")
    con.execute("CREATE TABLE player_game_stats (player_id BIGINT)")
    con.execute("CREATE TABLE goalie_game_stats (player_id BIGINT)")
    con.execute("CREATE TABLE rosters (season VARCHAR, player_id BIGINT)")
    return con


def test_draft_pick_candidates_excludes_dressed_and_rostered_players():
    con = _con()
    con.execute("INSERT INTO draft_picks VALUES (2024, 1, 1, 'ARI', 'Still', 'Prospect', 'C', 'CAN', 111, 'OHL')")
    con.execute("INSERT INTO draft_picks VALUES (2024, 1, 2, 'BOS', 'Already', 'Dressed', 'D', 'USA', 222, NULL)")
    con.execute("INSERT INTO draft_picks VALUES (2024, 1, 3, 'TOR', 'On', 'CurrentRoster', 'C', 'CAN', 333, NULL)")
    con.execute("INSERT INTO player_game_stats VALUES (222)")
    con.execute("INSERT INTO rosters VALUES ('2026-27', 333)")

    excluded = dressed_and_rostered_ids(con)
    assert excluded == {"222", "333"}

    candidates = draft_pick_candidates(con, excluded)
    player_ids = {c["player_id"] for c in candidates}
    assert player_ids == {"111"}


def test_draft_pick_candidates_maps_ari_picks_to_uta():
    con = _con()
    con.execute("INSERT INTO draft_picks VALUES (2023, 2, 40, 'ARI', 'Arizona', 'Pick', 'C', 'CAN', NULL, NULL)")
    candidates = draft_pick_candidates(con, excluded_ids=set())
    assert candidates[0]["team"] == "UTA"


def test_draft_pick_candidates_keeps_unlinked_picks_with_null_player_id():
    con = _con()
    con.execute("INSERT INTO draft_picks VALUES (2024, 7, 200, 'BOS', 'Never', 'Signed', 'G', 'SWE', NULL, NULL)")
    candidates = draft_pick_candidates(con, excluded_ids=set())
    assert len(candidates) == 1
    assert candidates[0]["player_id"] is None
    assert candidates[0]["source"] == "draft_pick"


# _apply_pool_rules tests -- CURRENT_SEASON is "2026-27" (start year 2026).

def _pick(draft_year, position="C", player_id=None, amateur_league=None, overall_pick=100):
    return {
        "player_id": player_id, "position": position, "draft_year": draft_year,
        "amateur_league": amateur_league, "draft_overall_pick": overall_pick, "source": "draft_pick",
    }


def test_apply_pool_rules_drops_skater_past_4_season_window():
    old = _pick(draft_year=2022)  # 2026 - 2022 = 4 -> expired for a skater
    recent = _pick(draft_year=2023)  # 2026 - 2023 = 3 -> still in window
    kept, drops = _apply_pool_rules([old, recent])
    assert kept == [recent]
    assert drops["pool_window_expired"] == 1


def test_apply_pool_rules_goalie_gets_the_longer_6_season_window():
    old_goalie = _pick(draft_year=2022, position="G")  # 4 seasons elapsed, fine for goalies (<6)
    kept, drops = _apply_pool_rules([old_goalie])
    assert kept == [old_goalie]
    assert drops["pool_window_expired"] == 0


def test_apply_pool_rules_drops_unsigned_chl_pick_after_2_seasons():
    lapsed = _pick(draft_year=2024, amateur_league="WHL", player_id=None)  # 2 seasons unsigned
    kept, drops = _apply_pool_rules([lapsed])
    assert kept == []
    assert drops["chl_rights_lapsed"] == 1


def test_apply_pool_rules_keeps_signed_chl_pick_past_2_seasons():
    signed = _pick(draft_year=2024, amateur_league="WHL", player_id="999")
    kept, drops = _apply_pool_rules([signed])
    assert kept == [signed]
    assert drops["chl_rights_lapsed"] == 0


def test_apply_pool_rules_keeps_non_chl_league_past_2_seasons_unsigned():
    ncaa = _pick(draft_year=2024, amateur_league="NCAA", player_id=None)
    kept, drops = _apply_pool_rules([ncaa])
    assert kept == [ncaa]


def test_apply_pool_rules_hard_cap_keeps_top_30_by_draft_position():
    picks = [_pick(draft_year=2026, overall_pick=i) for i in range(1, 36)]  # 35 picks, all in-window
    kept, drops = _apply_pool_rules(picks)
    assert len(kept) == 30
    assert drops["hard_cap_overflow"] == 5
    assert [p["draft_overall_pick"] for p in kept] == list(range(1, 31))


def test_apply_pool_rules_hard_cap_cuts_no_draft_position_entries_first():
    drafted = [_pick(draft_year=2026, overall_pick=i) for i in range(1, 30)]  # 29, all keepable
    endpoint_only = [
        {"player_id": "1", "position": "C", "source": "endpoint"},
        {"player_id": "2", "position": "C", "source": "endpoint"},
    ]  # no draft_year at all -- 2 more, 31 total, 1 over the cap
    kept, drops = _apply_pool_rules(drafted + endpoint_only)
    assert len(kept) == 30
    kept_endpoint = [p for p in kept if p["source"] == "endpoint"]
    assert len(kept_endpoint) == 1  # only one of the two endpoint-only entries survives
    assert all(p["source"] == "draft_pick" for p in kept if p not in kept_endpoint)
