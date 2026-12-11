"""Gzip-compressed on-disk cache. Paths are deterministic functions of the
same identifying parameters (source, kind, season/id) used to build each
source's URL, so re-running with the same inputs always resolves to the same
file -- that's what makes the cache resumable without a separate index.
"""
from __future__ import annotations

import gzip
from pathlib import Path


class Cache:
    def __init__(self, root: Path) -> None:
        self.root = Path(root)

    def read(self, path: Path) -> bytes | None:
        if not path.exists():
            return None
        with gzip.open(path, "rb") as f:
            return f.read()

    def write(self, path: Path, content: bytes) -> int:
        path.parent.mkdir(parents=True, exist_ok=True)
        tmp = path.with_suffix(path.suffix + ".tmp")
        with gzip.open(tmp, "wb") as f:
            f.write(content)
        tmp.replace(path)
        return path.stat().st_size

    def exists(self, path: Path) -> bool:
        return path.exists()
