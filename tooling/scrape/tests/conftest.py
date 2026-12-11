import json
from pathlib import Path

import pytest

SAMPLES_DIR = Path(__file__).resolve().parents[1] / "samples"


def load_sample(*parts: str) -> dict:
    with open(SAMPLES_DIR.joinpath(*parts), encoding="utf-8") as f:
        return json.load(f)


@pytest.fixture
def samples_dir() -> Path:
    return SAMPLES_DIR
