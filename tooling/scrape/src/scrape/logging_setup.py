"""File logging for long unattended runs. A silent stop (crash, external kill,
machine sleep) should leave evidence on disk: when it stopped, what it was
doing, and -- for ordinary Python exceptions -- the full traceback. Progress
lines every ~100 requests narrow down where an externally-killed process died
even when no exception was ever raised.
"""
from __future__ import annotations

import logging
import sys
import time
from pathlib import Path

logger = logging.getLogger("scrape")
_configured = False


def setup_logging(log_dir: Path) -> logging.Logger:
    """Idempotent: a `scrape all` run constructs many Ctx objects in one
    process (one per sub-command), but should produce a single log file."""
    global _configured
    if _configured:
        return logger

    log_dir.mkdir(parents=True, exist_ok=True)
    stamp = time.strftime("%Y%m%dT%H%M%SZ", time.gmtime())
    log_path = log_dir / f"scrape_{stamp}.log"

    handler = logging.FileHandler(log_path, encoding="utf-8")
    handler.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(message)s"))
    logger.addHandler(handler)
    logger.setLevel(logging.INFO)
    logger.propagate = False

    def _excepthook(exc_type, exc_value, exc_tb):
        logger.error("uncaught exception -- process exiting", exc_info=(exc_type, exc_value, exc_tb))
        sys.__excepthook__(exc_type, exc_value, exc_tb)

    sys.excepthook = _excepthook

    logger.info(f"logging to {log_path}")
    _configured = True
    return logger
