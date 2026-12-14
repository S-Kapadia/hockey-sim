import duckdb

from reality.writer import write_parquet


def test_write_and_read_round_trip(tmp_path):
    out = tmp_path / "t" / "data.parquet"
    n = write_parquet([{"a": 1, "b": "x"}, {"a": 2, "b": "y"}], out)
    assert n == 2
    assert out.exists()
    rows = duckdb.connect().execute(f"SELECT * FROM read_parquet('{out.as_posix()}') ORDER BY a").fetchall()
    assert rows == [(1, "x"), (2, "y")]


def test_empty_rows_skips_write(tmp_path):
    out = tmp_path / "t" / "data.parquet"
    n = write_parquet([], out)
    assert n == 0
    assert not out.exists()


def test_empty_rows_removes_stale_file(tmp_path):
    out = tmp_path / "t" / "data.parquet"
    write_parquet([{"a": 1}], out)
    assert out.exists()
    write_parquet([], out)
    assert not out.exists()
