"""Scope constants, mirrored from scrape.config (11-data-and-calibration.md,
15-build-roadmap.md: D2a consumes D1's raw files but is meant to run standalone --
no runtime dependency on the scrape package).
"""
from __future__ import annotations

import os
from pathlib import Path

SEASONS = ["2019-20", "2020-21", "2021-22", "2022-23", "2023-24", "2024-25", "2025-26"]
CURRENT_SEASON = "2026-27"
ALL_SEASONS = SEASONS + [CURRENT_SEASON]

CURRENT_TEAMS = [
    "ANA", "BOS", "BUF", "CAR", "CBJ", "CGY", "CHI", "COL", "DAL", "DET",
    "EDM", "FLA", "LAK", "MIN", "MTL", "NJD", "NSH", "NYI", "NYR", "OTT",
    "PHI", "PIT", "SEA", "SJS", "STL", "TBL", "TOR", "UTA", "VAN", "VGK",
    "WPG", "WSH",
]

DRAFT_YEARS = list(range(2015, 2027))

_PKG_ROOT = Path(__file__).resolve()
REPO_ROOT = _PKG_ROOT.parents[4]
DEFAULT_RAW_ROOT = Path(os.environ.get("SCRAPE_DATA_ROOT", REPO_ROOT / "data" / "raw"))
DEFAULT_CLEAN_ROOT = Path(os.environ.get("REALITY_CLEAN_ROOT", REPO_ROOT / "data" / "clean"))
DEFAULT_DB_PATH = Path(os.environ.get("REALITY_DB_PATH", REPO_ROOT / "data" / "reality.duckdb"))


def nhl_season_id(season: str) -> str:
    start = int(season.split("-")[0])
    return f"{start}{start + 1}"


def moneypuck_year(season: str) -> str:
    return season.split("-")[0]


def hr_award_year(season: str) -> int:
    start = int(season.split("-")[0])
    return start + 1


AWARD_YEARS = sorted({hr_award_year(s) for s in SEASONS})


def team_abbrevs_for_season(season: str) -> list[str]:
    teams = set(CURRENT_TEAMS)
    start_year = int(season.split("-")[0])
    if start_year <= 2020:
        teams.discard("SEA")
    if start_year <= 2023:
        teams.discard("UTA")
        teams.add("ARI")
    return sorted(teams)
