import duckdb

from reality.build.moneypuck import build_moneypuck_seasonsummary, seasonsummary_path

from conftest import write_gz_text

SKATERS_CSV = (
    "playerId,season,name,team,position,situation,games_played,icetime,I_F_shotAttempts,I_F_hits\n"
    "8480950,2023,Ilya Lyubushkin,TOR,D,all,74,100000.0,96.0,46.0\n"
    "8478402,2023,Connor McDavid,EDM,C,all,80,120000.0,300.0,20.0\n"
)
GOALIES_CSV = (
    "playerId,season,name,team,position,situation,games_played,icetime,xGoals,goals\n"
    "8478048,2023,Igor Shesterkin,NYR,G,all,55,315000.0,8.43,5.0\n"
)


def test_build_moneypuck_seasonsummary_reads_plain_gzip_csv_not_zip(raw_root, clean_root):
    write_gz_text(seasonsummary_path("skaters", "2023", "regular", raw_root), SKATERS_CSV)
    write_gz_text(seasonsummary_path("goalies", "2023", "regular", raw_root), GOALIES_CSV)

    counts = build_moneypuck_seasonsummary(raw_root, clean_root, ["2023-24"], game_type="regular")
    assert counts == {"2023-24": {"skaters": 2, "goalies": 1}}

    skaters_out = clean_root / "moneypuck_seasonsummary_skaters" / "season=2023-24" / "data.parquet"
    rows = duckdb.connect().execute(
        f"SELECT playerId, position, I_F_hits, season FROM read_parquet('{skaters_out.as_posix()}') ORDER BY playerId"
    ).fetchall()
    assert rows == [
        (8478402, "C", 20.0, "2023-24"),
        (8480950, "D", 46.0, "2023-24"),
    ]

    goalies_out = clean_root / "moneypuck_seasonsummary_goalies" / "season=2023-24" / "data.parquet"
    row = duckdb.connect().execute(
        f"SELECT playerId, xGoals FROM read_parquet('{goalies_out.as_posix()}')"
    ).fetchone()
    assert row == (8478048, 8.43)


def test_build_moneypuck_seasonsummary_missing_file_gives_zero_not_error(raw_root, clean_root):
    counts = build_moneypuck_seasonsummary(raw_root, clean_root, ["2024-25"], game_type="regular")
    assert counts == {"2024-25": {"skaters": 0, "goalies": 0}}
