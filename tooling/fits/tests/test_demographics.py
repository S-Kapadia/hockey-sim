from fits.demographics import _fix_surname_case, _latin, _locale_name_pools, all_reality_player_names


class FakeConnection:
    def execute(self, query):
        assert "FROM players" in query
        return self

    def fetchall(self):
        return [(" Alex  Example ",), ("Retired Player",), ("Alex Example",)]


def test_generated_country_name_pools_are_deterministic_latin_names():
    pools_a = _locale_name_pools("CAN")
    pools_b = _locale_name_pools("CAN")
    assert pools_a == pools_b
    assert [(pool["locale"], pool["weight"]) for pool in pools_a] == [("en_CA", 70), ("fr_CA", 30)]
    for pool in pools_a:
        first = [entry["name"] for entry in pool["first_names"]]
        last = [entry["name"] for entry in pool["last_names"]]
        assert first and last
        assert all(name.isascii() and "  " not in name for name in first + last)
        assert all("'" not in name for name in first)
        assert all(not name.casefold().endswith(("ova", "eva", "ina", "aya")) for name in last)
        assert "Fenrix" not in first and "Oskaren" not in first
    english_surnames = {entry["name"] for entry in pools_a[0]["last_names"]}
    assert {"O'Brien", "O'Connell", "O'Donnell", "O'Neill", "O'Connor"} <= english_surnames


def test_hockey_cyrillic_transliteration_has_no_apostrophes():
    assert _latin("Игорь", "RUS") == "Igor"
    assert _latin("Большаков", "RUS") == "Bolshakov"
    assert _latin("Васильев", "RUS") == "Vasilyev"
    assert _latin("Кузьмин", "RUS") == "Kuzmin"


def test_mac_casing_only_changes_known_mac_surnames_and_restores_o_surnames():
    assert _fix_surname_case("macdonald") == "MacDonald"
    assert _fix_surname_case("mackenzie") == "MacKenzie"
    assert _fix_surname_case("macias") == "Macias"
    assert _fix_surname_case("mack") == "Mack"
    assert _fix_surname_case("mackey") == "Mackey"
    for surname in ("O'Brien", "O'Connell", "O'Donnell", "O'Neill", "O'Connor"):
        assert _fix_surname_case(surname.lower()) == surname


def test_reality_name_export_includes_all_distinct_player_names_and_normalizes_spaces():
    assert all_reality_player_names(FakeConnection()) == ["Alex Example", "Retired Player"]
