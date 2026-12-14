"""Scope constants for D2c (standalone, no runtime dependency on reality/scrape --
reads tooling/reality's clean Parquet output directly, same convention as reality
reading scrape's raw output)."""
from __future__ import annotations

import os
from pathlib import Path

SEASONS = ["2019-20", "2020-21", "2021-22", "2022-23", "2023-24", "2024-25", "2025-26"]
HOME_ICE_SEASONS = [s for s in SEASONS if s != "2020-21"]  # no fans all season (11)

_PKG_ROOT = Path(__file__).resolve()
REPO_ROOT = _PKG_ROOT.parents[4]
DEFAULT_CLEAN_ROOT = Path(os.environ.get("REALITY_CLEAN_ROOT", REPO_ROOT / "data" / "clean"))
DEFAULT_PARAMS_OUT = Path(os.environ.get("FITS_PARAMS_OUT", REPO_ROOT / "params" / "fitted" / "base_rates.json"))
DEFAULT_REPORT_OUT = Path(os.environ.get("FITS_REPORT_OUT", REPO_ROOT / "docs" / "reports" / "d2c-base-rates.md"))
