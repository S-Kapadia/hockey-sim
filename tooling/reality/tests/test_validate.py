import duckdb

from reality import validate


def _con_with(tables: dict[str, list[dict]]) -> duckdb.DuckDBPyConnection:
    con = duckdb.connect()
    for name, rows in tables.items():
        con.execute(f"CREATE TABLE {name} AS SELECT * FROM (VALUES {_values(rows)}) AS t({_cols(rows)})")
    return con


def _cols(rows: list[dict]) -> str:
    return ", ".join(rows[0].keys())


def _values(rows: list[dict]) -> str:
    def lit(v):
        if v is None:
            return "NULL"
        if isinstance(v, str):
            return "'" + v.replace("'", "''") + "'"
        return str(v)
    return ", ".join("(" + ", ".join(lit(v) for v in r.values()) + ")" for r in rows)


def test_duplicate_rows_flags_repeated_keys():
    con = _con_with({"players": [{"player_id": 1}, {"player_id": 1}, {"player_id": 2}]})
    result = validate.duplicate_rows(con)
    row = next(r for r in result if r["table"] == "players")
    assert row["duplicate_key_groups"] == 1


def test_duplicate_rows_zero_when_keys_unique():
    con = _con_with({"players": [{"player_id": 1}, {"player_id": 2}]})
    result = validate.duplicate_rows(con)
    row = next(r for r in result if r["table"] == "players")
    assert row["duplicate_key_groups"] == 0


def test_orphan_player_ids_finds_references_missing_from_players():
    con = _con_with({
        "players": [{"player_id": 1}],
        "rosters": [{"player_id": 1}, {"player_id": 99}],
    })
    result = validate.orphan_player_ids(con)
    row = next(r for r in result if r["table"] == "rosters")
    assert row["orphans"] == 1


def test_orphan_player_ids_ignores_nulls():
    con = _con_with({
        "players": [{"player_id": 1}],
        "rosters": [{"player_id": 1}, {"player_id": None}],
    })
    result = validate.orphan_player_ids(con)
    row = next(r for r in result if r["table"] == "rosters")
    assert row["orphans"] == 0


def test_box_score_vs_pbp_goals_flags_shootout_mismatch():
    con = _con_with({
        "games": [
            {"season": "2023-24", "game_id": 1, "last_period_type": "REG", "home_score": 3, "away_score": 2},
            {"season": "2023-24", "game_id": 2, "last_period_type": "SO", "home_score": 3, "away_score": 2},
        ],
        "events": [
            {"game_id": 1, "type_desc_key": "goal"},
            {"game_id": 1, "type_desc_key": "goal"},
            {"game_id": 1, "type_desc_key": "goal"},
            {"game_id": 1, "type_desc_key": "goal"},
            {"game_id": 1, "type_desc_key": "goal"},
            # game 2: box score says 5 total, but every shootout attempt that
            # scored is also logged as a "goal" play -- 2 extra here.
            {"game_id": 2, "type_desc_key": "goal"},
            {"game_id": 2, "type_desc_key": "goal"},
            {"game_id": 2, "type_desc_key": "goal"},
            {"game_id": 2, "type_desc_key": "goal"},
            {"game_id": 2, "type_desc_key": "goal"},
            {"game_id": 2, "type_desc_key": "goal"},
            {"game_id": 2, "type_desc_key": "goal"},
        ],
    })
    result = validate.box_score_vs_pbp_goals(con)
    assert result["checked"] == 2
    assert len(result["mismatches"]) == 1
    assert result["mismatches"][0]["game_id"] == 2
    assert result["mismatches_by_period_type"] == {"SO": 1}
