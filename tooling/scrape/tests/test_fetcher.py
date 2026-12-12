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


def test_custom_transport_overrides_default_http_fetch(tmp_path, monkeypatch):
    """Hockey-Reference needs the curl transport (http.fetch_via_curl) instead
    of httpx -- fetch_and_cache must call whatever `transport` it's given,
    never fall back to the default, when one is passed."""
    cache = Cache(tmp_path)
    manifest = Manifest(tmp_path / "manifest.csv")
    path = tmp_path / "x.html.gz"

    def default_should_not_be_called(client, url):
        raise AssertionError("default http_fetch should not be used when transport is given")

    monkeypatch.setattr(fetcher_mod, "http_fetch", default_should_not_be_called)

    class FakeCurlResp:
        content = b"<html>via curl</html>"

    calls = []

    def fake_curl_transport(client, url):
        calls.append(url)
        return FakeCurlResp()

    content = fetch_and_cache(
        object(), NoopLimiter(), manifest, cache,
        url="https://www.hockey-reference.com/awards/voting-2024.html", path=path,
        source="hockey_reference", kind="awards", transport=fake_curl_transport,
    )
    assert content == b"<html>via curl</html>"
    assert calls == ["https://www.hockey-reference.com/awards/voting-2024.html"]
    row = manifest.get("https://www.hockey-reference.com/awards/voting-2024.html")
    assert row["status"] == "ok"


def test_default_transport_used_when_none_given(tmp_path, monkeypatch):
    cache = Cache(tmp_path)
    manifest = Manifest(tmp_path / "manifest.csv")
    path = tmp_path / "x.json.gz"

    class FakeResp:
        content = b"via default"

    monkeypatch.setattr(fetcher_mod, "http_fetch", lambda client, url: FakeResp())

    content = fetch_and_cache(
        object(), NoopLimiter(), manifest, cache,
        url="https://example.com/x", path=path, source="nhl_web", kind="pbp",
    )
    assert content == b"via default"
