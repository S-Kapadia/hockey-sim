import duckdb

from reality.build.drafts import build_draft_picks, draft_path

from conftest import write_gz_json


def test_build_draft_picks_links_via_draft_details_year_and_overall_pick(raw_root, clean_root):
    write_gz_json(draft_path(2016, raw_root), {
        "picks": [
            {"round": 1, "pickInRound": 7, "overallPick": 7, "teamId": 53, "teamAbbrev": "ARI",
             "firstName": {"default": "Clayton"}, "lastName": {"default": "Keller"},
             "positionCode": "C", "countryCode": "USA"},
            {"round": 1, "pickInRound": 1, "overallPick": 1, "teamId": 22, "teamAbbrev": "EDM",
             "firstName": {"default": "Auston"}, "lastName": {"default": "Nobody"},
             "positionCode": "C", "countryCode": "CAN"},
        ]
    })
    # Only one of the two picks has a matching player landing page.
    write_gz_json(raw_root / "nhl_web" / "player" / "8479343.json.gz", {
        "playerId": 8479343,
        "draftDetails": {"year": 2016, "teamAbbrev": "ARI", "round": 1, "pickInRound": 7, "overallPick": 7},
    })

    n = build_draft_picks(raw_root, clean_root, [2016])
    assert n == 2

    out = clean_root / "draft_picks" / "data.parquet"
    rows = duckdb.connect().execute(
        f"SELECT overall_pick, player_id, first_name, last_name FROM read_parquet('{out.as_posix()}') ORDER BY overall_pick"
    ).fetchall()
    # firstName/lastName are localized {"default": "..."} dicts on the real
    # endpoint (confirmed live) -- must come out as plain strings, not dicts.
    assert rows == [(1, None, "Auston", "Nobody"), (7, 8479343, "Clayton", "Keller")]


def test_build_draft_picks_requires_matching_year_not_just_overall_pick(raw_root, clean_root):
    """A player drafted 7th overall in a *different* year must not link to a
    pick that merely shares the overall_pick number."""
    write_gz_json(draft_path(2017, raw_root), {
        "picks": [{"round": 1, "pickInRound": 7, "overallPick": 7, "teamId": 1, "teamAbbrev": "BOS",
                   "firstName": "Someone", "lastName": "Else", "positionCode": "D", "countryCode": "CAN"}]
    })
    write_gz_json(raw_root / "nhl_web" / "player" / "8479343.json.gz", {
        "playerId": 8479343,
        "draftDetails": {"year": 2016, "teamAbbrev": "ARI", "round": 1, "pickInRound": 7, "overallPick": 7},
    })

    build_draft_picks(raw_root, clean_root, [2017])
    out = clean_root / "draft_picks" / "data.parquet"
    row = duckdb.connect().execute(f"SELECT player_id FROM read_parquet('{out.as_posix()}')").fetchone()
    assert row == (None,)
