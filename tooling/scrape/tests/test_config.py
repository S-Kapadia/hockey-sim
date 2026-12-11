from scrape.config import hr_award_year, moneypuck_year, nhl_season_id, team_abbrevs_for_season


def test_nhl_season_id():
    assert nhl_season_id("2023-24") == "20232024"
    assert nhl_season_id("2019-20") == "20192020"


def test_moneypuck_year():
    assert moneypuck_year("2023-24") == "2023"
    assert moneypuck_year("2019-20") == "2019"


def test_hr_award_year():
    assert hr_award_year("2022-23") == 2023
    assert hr_award_year("2019-20") == 2020


def test_seattle_absent_before_2021_22():
    assert "SEA" not in team_abbrevs_for_season("2019-20")
    assert "SEA" not in team_abbrevs_for_season("2020-21")


def test_seattle_present_from_2021_22():
    assert "SEA" in team_abbrevs_for_season("2021-22")
    assert "SEA" in team_abbrevs_for_season("2025-26")


def test_arizona_present_through_final_season():
    teams = team_abbrevs_for_season("2023-24")
    assert "ARI" in teams
    assert "UTA" not in teams


def test_utah_present_after_relocation():
    teams = team_abbrevs_for_season("2024-25")
    assert "UTA" in teams
    assert "ARI" not in teams


def test_team_count_is_always_32_in_scope():
    for season in ["2021-22", "2022-23", "2023-24", "2024-25", "2025-26", "2026-27"]:
        assert len(team_abbrevs_for_season(season)) == 32
    # 2019-20 and 2020-21 had 31 teams (no Seattle yet)
    assert len(team_abbrevs_for_season("2019-20")) == 31
