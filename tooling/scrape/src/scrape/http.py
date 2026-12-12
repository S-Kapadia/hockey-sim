"""HTTP client with retry/backoff on 429/5xx/timeouts. 404s are not retried --
callers decide whether a 404 means "legitimately doesn't exist" (e.g. a team
that didn't exist that season) or a real problem.
"""
from __future__ import annotations

import os
import subprocess
import tempfile

import httpx
from tenacity import retry, retry_if_exception, stop_after_attempt, wait_exponential_jitter

from .config import USER_AGENT

RETRYABLE_STATUS = {429, 500, 502, 503, 504}


def make_client(timeout: float = 30.0) -> httpx.Client:
    return httpx.Client(headers={"User-Agent": USER_AGENT}, timeout=timeout, follow_redirects=True)


def _should_retry(exc: BaseException) -> bool:
    if isinstance(exc, httpx.TransportError):
        return True
    if isinstance(exc, httpx.HTTPStatusError):
        return exc.response.status_code in RETRYABLE_STATUS
    return False


@retry(
    retry=retry_if_exception(_should_retry),
    stop=stop_after_attempt(5),
    wait=wait_exponential_jitter(initial=1, max=30),
    reraise=True,
)
def fetch(client: httpx.Client, url: str) -> httpx.Response:
    resp = client.get(url)
    resp.raise_for_status()
    return resp


class CurlResponse:
    def __init__(self, status_code: int, content: bytes) -> None:
        self.status_code = status_code
        self.content = content


def _curl_get(url: str, timeout: float = 30.0) -> CurlResponse:
    fd, tmp_path = tempfile.mkstemp()
    os.close(fd)
    try:
        result = subprocess.run(
            ["curl", "-s", "-A", USER_AGENT, "-o", tmp_path, "-w", "%{http_code}",
             "--max-time", str(int(timeout)), url],
            capture_output=True, text=True, check=True,
        )
        status_code = int(result.stdout.strip())
        with open(tmp_path, "rb") as f:
            content = f.read()
    finally:
        os.unlink(tmp_path)
    return CurlResponse(status_code, content)


@retry(
    retry=retry_if_exception(_should_retry),
    stop=stop_after_attempt(5),
    wait=wait_exponential_jitter(initial=1, max=30),
    reraise=True,
)
def fetch_via_curl(client: httpx.Client, url: str) -> CurlResponse:
    """Fallback transport for hosts whose WAF fingerprints the TLS/HTTP
    client stack rather than anything about the request content -- verified
    live: Hockey-Reference returns 403 to httpx but 200 to curl for the
    identical URL and User-Agent (ENDPOINTS.md). Same UA, same rate limiter,
    same retry/backoff; only the transport differs. `client` is unused, kept
    for interface compatibility with `fetch` so fetch_and_cache can swap
    transports per-source without changing its own signature.
    """
    resp = _curl_get(url)
    if resp.status_code != 200:
        request = httpx.Request("GET", url)
        response = httpx.Response(resp.status_code, request=request)
        raise httpx.HTTPStatusError(f"curl returned {resp.status_code}", request=request, response=response)
    return resp
