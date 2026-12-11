from scrape.cache import Cache


def test_write_then_read_roundtrip(tmp_path):
    cache = Cache(tmp_path)
    path = tmp_path / "a" / "b.json.gz"
    size = cache.write(path, b'{"hello": "world"}')
    assert size > 0
    assert path.exists()
    assert cache.read(path) == b'{"hello": "world"}'


def test_read_missing_returns_none(tmp_path):
    cache = Cache(tmp_path)
    assert cache.read(tmp_path / "nope.json.gz") is None


def test_exists(tmp_path):
    cache = Cache(tmp_path)
    path = tmp_path / "x.json.gz"
    assert cache.exists(path) is False
    cache.write(path, b"data")
    assert cache.exists(path) is True


def test_write_overwrites(tmp_path):
    cache = Cache(tmp_path)
    path = tmp_path / "x.json.gz"
    cache.write(path, b"first")
    cache.write(path, b"second, and longer")
    assert cache.read(path) == b"second, and longer"


def test_same_inputs_produce_same_path():
    # Determinism: this is what fetch_and_cache relies on for resumability --
    # given the same (source, kind, id) a path-builder must return the same path.
    from scrape.sources.games import pbp_path

    assert pbp_path(2023020001) == pbp_path(2023020001)
    assert pbp_path(2023020001) != pbp_path(2023020002)
