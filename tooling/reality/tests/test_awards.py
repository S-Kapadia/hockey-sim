import json

from reality.build.awards import award_html_path, build_award_votes, _parse_table

from conftest import write_gz_text

HART_TABLE = """
<table id="hart_stats">
<thead>
<tr class="over_header"><th data-stat="" colspan="2"></th></tr>
<tr>
  <th data-stat="place">Place</th><th data-stat="player">Player</th>
  <th data-stat="age">Age</th><th data-stat="team_id">Tm</th>
  <th data-stat="pos">Pos</th><th data-stat="votes">Votes</th>
  <th data-stat="pct_of_vote">Vote%</th><th data-stat="goals">G</th>
</tr>
</thead>
<tbody>
<tr>
  <td data-stat="place">1</td>
  <td data-stat="player"><a href="/players/x/mcdavco01.html">Connor McDavid</a></td>
  <td data-stat="age">26</td><td data-stat="team_id">EDM</td>
  <td data-stat="pos">C</td><td data-stat="votes">1930</td>
  <td data-stat="pct_of_vote">.980</td><td data-stat="goals">64</td>
</tr>
<tr class="thead">
  <th data-stat="place">Place</th><th data-stat="player">Player</th>
</tr>
<tr>
  <td data-stat="place">2</td>
  <td data-stat="player">Nathan MacKinnon</td>
  <td data-stat="age">27</td><td data-stat="team_id">COL</td>
  <td data-stat="pos">C</td><td data-stat="votes">900</td>
  <td data-stat="pct_of_vote">.450</td><td data-stat="goals">42</td>
</tr>
</tbody>
</table>
"""


def test_parse_table_extracts_rows_and_strips_tags():
    rows = _parse_table(HART_TABLE, "hart")
    assert len(rows) == 2
    assert rows[0]["player"] == "Connor McDavid"  # <a> tag stripped
    assert rows[0]["votes"] == "1930"
    assert rows[1]["player"] == "Nathan MacKinnon"


def test_parse_table_skips_repeated_header_rows():
    rows = _parse_table(HART_TABLE, "hart")
    places = [r["place"] for r in rows]
    assert places == ["1", "2"]  # the mid-table "thead" row never appears


def test_parse_table_missing_table_returns_empty():
    assert _parse_table("<html>no tables here</html>", "hart") == []


def test_parse_table_unwraps_html_comment():
    commented = f"<!--\n{HART_TABLE}\n-->"
    rows = _parse_table(commented, "hart")
    assert len(rows) == 2
    assert rows[0]["player"] == "Connor McDavid"


def test_build_award_votes_promotes_known_fields_and_keeps_rest_in_extra(raw_root, clean_root):
    write_gz_text(award_html_path(2023, raw_root), HART_TABLE)

    n = build_award_votes(raw_root, clean_root, [2023])
    assert n == 2

    import duckdb
    out = clean_root / "award_votes" / "data.parquet"
    rows = duckdb.connect().execute(
        f"SELECT * FROM read_parquet('{out.as_posix()}') ORDER BY place"
    ).fetchall()
    cols = [d[0] for d in duckdb.connect().execute(f"SELECT * FROM read_parquet('{out.as_posix()}')").description]
    first = dict(zip(cols, rows[0]))

    assert first["award"] == "hart"
    assert first["season_award_year"] == 2023
    assert first["player"] == "Connor McDavid"
    assert first["team_abbrev"] == "EDM"
    extra = json.loads(first["extra"])
    assert extra["goals"] == "64"
