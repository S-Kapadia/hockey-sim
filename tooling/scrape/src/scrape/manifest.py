"""CSV-backed manifest of every fetch attempt: url, source, kind, season,
status, fetched_at, bytes, path, error. Dedup'd by URL -- the manifest is the
single source of truth for `scrape coverage` and `scrape retry-failed`.
"""
from __future__ import annotations

import csv
from dataclasses import asdict, dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from threading import Lock

COLUMNS = ["url", "source", "kind", "season", "status", "fetched_at", "bytes", "path", "error"]


def now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


@dataclass
class ManifestRow:
    url: str
    source: str
    kind: str
    season: str = ""
    status: str = "ok"  # "ok" | "not_found" | "failed"
    fetched_at: str = field(default_factory=now_iso)
    bytes: int = 0
    path: str = ""
    error: str = ""


class Manifest:
    def __init__(self, path: Path) -> None:
        self.path = Path(path)
        self._lock = Lock()
        self._rows: dict[str, dict] = {}
        self._load()

    def _load(self) -> None:
        if not self.path.exists():
            return
        with open(self.path, newline="", encoding="utf-8") as f:
            for row in csv.DictReader(f):
                self._rows[row["url"]] = row

    def get(self, url: str) -> dict | None:
        return self._rows.get(url)

    def upsert(self, row: ManifestRow) -> None:
        with self._lock:
            existed = row.url in self._rows
            self._rows[row.url] = {k: str(v) for k, v in asdict(row).items()}
            if existed:
                self._rewrite()
            else:
                self._append(row)

    def _append(self, row: ManifestRow) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        write_header = not self.path.exists()
        with open(self.path, "a", newline="", encoding="utf-8") as f:
            writer = csv.DictWriter(f, fieldnames=COLUMNS)
            if write_header:
                writer.writeheader()
            writer.writerow(asdict(row))

    def _rewrite(self) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.path.with_suffix(".tmp")
        with open(tmp, "w", newline="", encoding="utf-8") as f:
            writer = csv.DictWriter(f, fieldnames=COLUMNS)
            writer.writeheader()
            for row in self._rows.values():
                writer.writerow(row)
        tmp.replace(self.path)

    def all_rows(self) -> list[dict]:
        return list(self._rows.values())

    def failed(self) -> list[dict]:
        return [r for r in self._rows.values() if r["status"] == "failed"]

    def by_source_kind(self, source: str, kind: str) -> list[dict]:
        return [r for r in self._rows.values() if r["source"] == source and r["kind"] == kind]
