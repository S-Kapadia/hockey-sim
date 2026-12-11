import httpx

import scrape.fetcher as fetcher_mod
from scrape.cache import Cache
from scrape.fetcher import fetch_and_cache
from scrape.manifest import Manifest


class ExplodingLimiter:
    def acquire(self):
        raise AssertionError("limiter.acquire() should not be called on a cache hit")


class ExplodingClient:
    def get(self, url):
        raise AssertionError("client.get() should not be called on a cache hit")


class NoopLimiter:
    def acquire(self):
        pass


def test_cache_hit_never_touches_network(tmp_path):
    cache = Cache(tmp_path)
    manifest = Manifest(tmp_path / "manifest.csv")
    path = tmp_path / "x.json.gz"
    cache.write(path, b'{"cached": true}')

    content = fetch_and_cache(
        ExplodingClient(), ExplodingLimiter(), manifest, cache,
        url="https://example.com/x", path=path, source="nhl_web", kind="pbp",
    )
    assert content == b'{"cached": true}'


def test_successful_fetch_writes_cache_and_ok_manifest_row(tmp_path, monkeypatch):
    cache = Cache(tmp_path)
    manifest = Manifest(tmp_path / "manifest.csv")
    path = tmp_path / "x.json.gz"

    class FakeResp:
        content = b"fresh"

    monkeypatch.setattr(fetcher_mod, "http_fetch", lambda client, url: FakeResp())

    content = fetch_and_cache(
        object(), NoopLimiter(), manifest, cache,
        url="https://example.com/x", path=path, source="nhl_web", kind="pbp", season="2023-24",
    )
    assert content == b"fresh"
    assert cache.read(path) == b"fresh"
    row = manifest.get("https://example.com/x")
    assert row["status"] == "ok"
    assert row["season"] == "2023-24"


def test_404_recorded_as_not_found_and_returns_none(tmp_path, monkeypatch):
    cache = Cache(tmp_path)
    manifest = Manifest(tmp_path / "manifest.csv")
    path = tmp_path / "x.json.gz"

    def raise_404(client, url):
        request = httpx.Request("GET", url)
        response = httpx.Response(404, request=request)
        raise httpx.HTTPStatusError("not found", request=request, response=response)

    monkeypatch.setattr(fetcher_mod, "http_fetch", raise_404)

    content = fetch_and_cache(
        object(), NoopLimiter(), manifest, cache,
        url="https://example.com/missing", path=path, source="nhl_web", kind="roster",
    )
    assert content is None
    assert cache.read(path) is None
    row = manifest.get("https://example.com/missing")
    assert row["status"] == "not_found"


def test_transport_error_recorded_as_failed_and_returns_none(tmp_path, monkeypatch):
    cache = Cache(tmp_path)
    manifest = Manifest(tmp_path / "manifest.csv")
    path = tmp_path / "x.json.gz"

    def raise_timeout(client, url):
        raise httpx.ConnectTimeout("timed out")

    monkeypatch.setattr(fetcher_mod, "http_fetch", raise_timeout)

    content = fetch_and_cache(
        object(), NoopLimiter(), manifest, cache,
        url="https://example.com/flaky", path=path, source="nhl_web", kind="pbp",
    )
    assert content is None
    row = manifest.get("https://example.com/flaky")
    assert row["status"] == "failed"
