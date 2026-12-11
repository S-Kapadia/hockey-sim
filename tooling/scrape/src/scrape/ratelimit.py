"""Simple per-source rate limiting (leaky bucket, one request at a time)."""
from __future__ import annotations

import time
from typing import Callable


class RateLimiter:
    """Blocks `acquire()` until at least 1/rate_per_sec seconds have passed
    since the previous acquire. Clock/sleep are injectable for tests."""

    def __init__(
        self,
        rate_per_sec: float,
        clock: Callable[[], float] = time.monotonic,
        sleep: Callable[[float], None] = time.sleep,
    ) -> None:
        if rate_per_sec <= 0:
            raise ValueError("rate_per_sec must be > 0")
        self.min_interval = 1.0 / rate_per_sec
        self._clock = clock
        self._sleep = sleep
        self._next_allowed: float | None = None

    def acquire(self) -> None:
        now = self._clock()
        if self._next_allowed is not None and now < self._next_allowed:
            self._sleep(self._next_allowed - now)
            now = self._next_allowed
        self._next_allowed = now + self.min_interval
