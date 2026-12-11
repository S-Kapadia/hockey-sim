from scrape.ratelimit import RateLimiter


class FakeClock:
    def __init__(self):
        self.t = 0.0

    def now(self) -> float:
        return self.t

    def sleep(self, seconds: float) -> None:
        self.t += seconds


def test_first_acquire_does_not_sleep():
    clock = FakeClock()
    limiter = RateLimiter(2.0, clock=clock.now, sleep=clock.sleep)  # 0.5s min interval
    limiter.acquire()
    assert clock.t == 0.0


def test_back_to_back_acquire_waits_min_interval():
    clock = FakeClock()
    limiter = RateLimiter(2.0, clock=clock.now, sleep=clock.sleep)  # 0.5s min interval
    limiter.acquire()
    limiter.acquire()
    assert clock.t == 0.5


def test_no_sleep_if_enough_time_already_passed():
    clock = FakeClock()
    limiter = RateLimiter(2.0, clock=clock.now, sleep=clock.sleep)
    limiter.acquire()
    clock.t += 10.0  # plenty of time passes externally
    limiter.acquire()
    assert clock.t == 10.0  # no extra sleep needed


def test_three_calls_enforce_cumulative_spacing():
    clock = FakeClock()
    limiter = RateLimiter(10.0, clock=clock.now, sleep=clock.sleep)  # 0.1s min interval
    for _ in range(3):
        limiter.acquire()
    assert clock.t == 0.2


def test_rejects_non_positive_rate():
    import pytest

    with pytest.raises(ValueError):
        RateLimiter(0)
