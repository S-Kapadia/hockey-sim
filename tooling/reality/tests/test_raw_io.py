import gzip
import io
import zipfile

from reality.raw_io import extract_single_csv_from_zip, read_gz_bytes, read_gz_json, read_gz_text


def test_read_gz_json_round_trip(tmp_path):
    path = tmp_path / "x.json.gz"
    with gzip.open(path, "wb") as f:
        f.write(b'{"a": 1}')
    assert read_gz_json(path) == {"a": 1}


def test_read_gz_text_round_trip(tmp_path):
    path = tmp_path / "x.html.gz"
    with gzip.open(path, "wb") as f:
        f.write("<html>é</html>".encode("utf-8"))
    assert read_gz_text(path) == "<html>é</html>"


def test_read_missing_file_returns_none(tmp_path):
    assert read_gz_bytes(tmp_path / "missing.gz") is None
    assert read_gz_json(tmp_path / "missing.gz") is None
    assert read_gz_text(tmp_path / "missing.gz") is None


def test_extract_single_csv_from_zip_unwraps_gzip_then_zip(tmp_path):
    """MoneyPuck downloads are a ZIP (one CSV inside, under a long internal
    path) that scrape's cache then gzips on top -- double unwrap."""
    csv_bytes = b"a,b\n1,2\n"
    zip_buf = io.BytesIO()
    with zipfile.ZipFile(zip_buf, "w") as zf:
        zf.writestr("my stuff/var/www/html/moneypuck/downloads/shots_2023.csv", csv_bytes)

    path = tmp_path / "2023.zip.gz"
    with gzip.open(path, "wb") as f:
        f.write(zip_buf.getvalue())

    assert extract_single_csv_from_zip(path) == csv_bytes
