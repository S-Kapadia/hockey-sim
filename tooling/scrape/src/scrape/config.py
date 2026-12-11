"""Scope constants and season/team ID conventions.

See tooling/scrape/ENDPOINTS.md for how each of these was verified.
"""
from __future__ import annotations

import os
from pathlib import Path

USER_AGENT = "hockey-sim-scraper/0.1 (personal research project)"

# Full NHL team-season scope.
SEASONS = ["2019-20", "2020-21", "2021-22", "2022-23", "2023-24", "2024-25", "2025-26"]
CURRENT_SEASON = "2026-27"
ALL_SEASONS = SEASONS + [CURRENT_SEASON]

# Confirmed live via /v1/standings/now on 2026-12-11 (ENDPOINTS.md). Used as the
# default/fallback team list; `scrape rosters`/`scrape prospects` prefer fetching
# this dynamically but fall back to this constant if that fetch fails.
CURRENT_TEAMS = [
    "ANA", "BOS", "BUF", "CAR", "CBJ", "CGY", "CHI", "COL", "DAL", "DET",
    "EDM", "FLA", "LAK", "MIN", "MTL", "NJD", "NSH", "NYI", "NYR", "OTT",
    "PHI", "PIT", "SEA", "SJS", "STL", "TBL", "TOR", "UTA", "VAN", "VGK",
    "WPG", "WSH",
]

# Draft-pick scope: 2015 onward, through the current (2026) draft.
DRAFT_YEARS = list(range(2015, 2027))

_PKG_ROOT = Path(__file__).resolve()
REPO_ROOT = _PKG_ROOT.parents[4]
DEFAULT_DATA_ROOT = Path(os.environ.get("SCRAPE_DATA_ROOT", REPO_ROOT / "data" / "raw"))


def nhl_season_id(season: str) -> str:
    """"2023-24" -> "20232024" (NHL web/stats API season ID convention)."""
    start = int(season.split("-")[0])
    return f"{start}{start + 1}"


def moneypuck_year(season: str) -> str:
    """"2023-24" -> "2023" (MoneyPuck keys files by the starting year only)."""
    return season.split("-")[0]


def hr_award_year(season: str) -> int:
    """"2022-23" -> 2023 (Hockey-Reference keys award pages by the season's end year)."""
    start = int(season.split("-")[0])
    return start + 1


AWARD_YEARS = sorted({hr_award_year(s) for s in SEASONS})


def team_abbrevs_for_season(season: str) -> list[str]:
    """Which of CURRENT_TEAMS' 32 abbreviations actually existed in a given season.

    Two real roster changes in scope (ENDPOINTS.md):
    - Seattle (SEA) joined for 2021-22; not present in 2019-20 or 2020-21.
    - Arizona (ARI) played through 2023-24 and relocated to Utah (UTA) for 2024-25.
    """
    teams = set(CURRENT_TEAMS)
    start_year = int(season.split("-")[0])
    if start_year <= 2020:
        teams.discard("SEA")
    if start_year <= 2023:
        teams.discard("UTA")
        teams.add("ARI")
    return sorted(teams)
