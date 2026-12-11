from scrape.manifest import Manifest, ManifestRow


def test_upsert_new_row_then_get(tmp_path):
    m = Manifest(tmp_path / "manifest.csv")
    m.upsert(ManifestRow(url="https://x/1", source="nhl_web", kind="pbp", season="2023-24", status="ok", bytes=100, path="p"))
    row = m.get("https://x/1")
    assert row is not None
    assert row["status"] == "ok"
    assert row["bytes"] == "100"


def test_upsert_existing_row_updates_status(tmp_path):
    m = Manifest(tmp_path / "manifest.csv")
    m.upsert(ManifestRow(url="https://x/1", source="nhl_web", kind="pbp", status="failed", error="boom"))
    m.upsert(ManifestRow(url="https://x/1", source="nhl_web", kind="pbp", status="ok", bytes=50, path="p"))
    row = m.get("https://x/1")
    assert row["status"] == "ok"
    assert row["bytes"] == "50"


def test_persists_across_reload(tmp_path):
    path = tmp_path / "manifest.csv"
    m1 = Manifest(path)
    m1.upsert(ManifestRow(url="https://x/1", source="nhl_web", kind="pbp", status="ok"))
    m1.upsert(ManifestRow(url="https://x/2", source="nhl_web", kind="boxscore", status="failed", error="timeout"))

    m2 = Manifest(path)
    assert m2.get("https://x/1")["status"] == "ok"
    assert m2.get("https://x/2")["status"] == "failed"
    assert len(m2.all_rows()) == 2


def test_failed_filters_by_status(tmp_path):
    m = Manifest(tmp_path / "manifest.csv")
    m.upsert(ManifestRow(url="https://x/1", source="nhl_web", kind="pbp", status="ok"))
    m.upsert(ManifestRow(url="https://x/2", source="nhl_web", kind="pbp", status="failed"))
    m.upsert(ManifestRow(url="https://x/3", source="nhl_web", kind="pbp", status="not_found"))
    failed = m.failed()
    assert len(failed) == 1
    assert failed[0]["url"] == "https://x/2"


def test_by_source_kind(tmp_path):
    m = Manifest(tmp_path / "manifest.csv")
    m.upsert(ManifestRow(url="https://x/1", source="nhl_web", kind="pbp", status="ok"))
    m.upsert(ManifestRow(url="https://x/2", source="nhl_web", kind="boxscore", status="ok"))
    m.upsert(ManifestRow(url="https://x/3", source="moneypuck", kind="pbp", status="ok"))
    rows = m.by_source_kind("nhl_web", "pbp")
    assert [r["url"] for r in rows] == ["https://x/1"]
