"""Scope constants for D2c (standalone, no runtime dependency on reality/scrape --
reads tooling/reality's clean Parquet output directly, same convention as reality
reading scrape's raw output)."""
from __future__ import annotations

import os
from pathlib import Path

SEASONS = ["2019-20", "2020-21", "2021-22", "2022-23", "2023-24", "2024-25", "2025-26"]
HOME_ICE_SEASONS = [s for s in SEASONS if s != "2020-21"]  # no fans all season (11)

# D2d: current season (01's Year 1 slot-matching target) and its 32 teams.
CURRENT_SEASON = "2026-27"
CURRENT_TEAMS = [
    "ANA", "BOS", "BUF", "CAR", "CBJ", "CGY", "CHI", "COL", "DAL", "DET",
    "EDM", "FLA", "LAK", "MIN", "MTL", "NJD", "NSH", "NYI", "NYR", "OTT",
    "PHI", "PIT", "SEA", "SJS", "STL", "TBL", "TOR", "UTA", "VAN", "VGK",
    "WPG", "WSH",
]
# Arizona (ARI) relocated to Utah (UTA) for 2024-25 (scrape's ENDPOINTS.md) --
# draft picks made while the franchise was ARI still hold their rights under
# the team's current identity.
FRANCHISE_RELOCATIONS = {"ARI": "UTA"}


def current_franchise(team_abbrev: str) -> str:
    return FRANCHISE_RELOCATIONS.get(team_abbrev, team_abbrev)


DRAFT_YEARS_ALL = list(range(2015, 2027))
# D2d prospect pools (05's "max seasons in pool": 4 for skaters, 6 for goalies)
# -- recent drafts relative to CURRENT_SEASON's 2026 draft.
PROSPECT_DRAFT_YEARS_SKATERS = list(range(2022, 2027))  # last 5 drafts incl. 2026
PROSPECT_DRAFT_YEARS_GOALIES = list(range(2021, 2027))  # last 6 drafts incl. 2026

_PKG_ROOT = Path(__file__).resolve()
REPO_ROOT = _PKG_ROOT.parents[4]
DEFAULT_RAW_ROOT = Path(os.environ.get("SCRAPE_DATA_ROOT", REPO_ROOT / "data" / "raw"))
DEFAULT_CLEAN_ROOT = Path(os.environ.get("REALITY_CLEAN_ROOT", REPO_ROOT / "data" / "clean"))
DEFAULT_PARAMS_OUT = Path(os.environ.get("FITS_PARAMS_OUT", REPO_ROOT / "params" / "fitted" / "base_rates.json"))
DEFAULT_REPORT_OUT = Path(os.environ.get("FITS_REPORT_OUT", REPO_ROOT / "docs" / "reports" / "d2c-base-rates.md"))

REPORTS_DIR = REPO_ROOT / "docs" / "reports"
PARAMS_DIR = REPO_ROOT / "params" / "fitted"
