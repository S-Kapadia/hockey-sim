"""Tests for the curl fallback transport (scrape.http.fetch_via_curl /
_curl_get) -- used for Hockey-Reference, whose WAF returns 403 to httpx but
200 to curl for the identical URL/User-Agent (ENDPOINTS.md / PROGRESS.md).

subprocess.run is monkeypatched throughout -- no real curl process or
network call happens in this test file.
"""
import httpx
import pytest

import scrape.http as http_mod
from scrape.http import CurlResponse, _curl_get, fetch_via_curl


class FakeCompletedProcess:
    def __init__(self, stdout: str):
        self.stdout = stdout


def test_curl_get_writes_content_and_parses_status(monkeypatch):
    def fake_run(cmd, capture_output, text, check):
        out_path = cmd[cmd.index("-o") + 1]
        with open(out_path, "wb") as f:
            f.write(b"hello world")
        return FakeCompletedProcess(stdout="200")

    monkeypatch.setattr(http_mod.subprocess, "run", fake_run)

    resp = _curl_get("https://example.com/x")
    assert resp.status_code == 200
    assert resp.content == b"hello world"


def test_curl_get_cleans_up_temp_file(monkeypatch, tmp_path):
    seen_path = {}

    def fake_run(cmd, capture_output, text, check):
        out_path = cmd[cmd.index("-o") + 1]
        seen_path["path"] = out_path
        with open(out_path, "wb") as f:
            f.write(b"x")
        return FakeCompletedProcess(stdout="200")

    monkeypatch.setattr(http_mod.subprocess, "run", fake_run)
    _curl_get("https://example.com/x")

    import os
    assert not os.path.exists(seen_path["path"])


def test_curl_get_includes_user_agent_in_command(monkeypatch):
    from scrape.config import USER_AGENT

    captured_cmd = {}

    def fake_run(cmd, capture_output, text, check):
        captured_cmd["cmd"] = cmd
        out_path = cmd[cmd.index("-o") + 1]
        with open(out_path, "wb") as f:
            f.write(b"")
        return FakeCompletedProcess(stdout="200")

    monkeypatch.setattr(http_mod.subprocess, "run", fake_run)
    _curl_get("https://example.com/x")

    cmd = captured_cmd["cmd"]
    assert cmd[cmd.index("-A") + 1] == USER_AGENT


def test_fetch_via_curl_returns_response_on_200(monkeypatch):
    monkeypatch.setattr(http_mod, "_curl_get", lambda url, timeout=30.0: CurlResponse(200, b"ok content"))
    resp = fetch_via_curl(client=None, url="https://example.com/x")
    assert resp.content == b"ok content"


def test_fetch_via_curl_raises_http_status_error_on_403(monkeypatch):
    monkeypatch.setattr(http_mod, "_curl_get", lambda url, timeout=30.0: CurlResponse(403, b"blocked"))
    with pytest.raises(httpx.HTTPStatusError) as exc_info:
        fetch_via_curl(client=None, url="https://example.com/x")
    assert exc_info.value.response.status_code == 403
