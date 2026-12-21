from fits.demographics import _latin_name_pool, all_reality_player_names


class FakeConnection:
    def execute(self, query):
        assert "FROM players" in query
        return self

    def fetchall(self):
        return [(" Alex  Example ",), ("Retired Player",), ("Alex Example",)]


def test_generated_country_name_pools_are_deterministic_latin_names():
    first_a, last_a = _latin_name_pool("CAN")
    first_b, last_b = _latin_name_pool("CAN")
    assert first_a == first_b and last_a == last_b
    assert first_a and last_a
    assert all(name.isascii() and "  " not in name for name in first_a + last_a)
    assert "Fenrix" not in first_a and "Oskaren" not in first_a


def test_reality_name_export_includes_all_distinct_player_names_and_normalizes_spaces():
    assert all_reality_player_names(FakeConnection()) == ["Alex Example", "Retired Player"]
