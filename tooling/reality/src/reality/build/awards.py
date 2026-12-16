"""award_votes: one row per player per award per year, parsed from
Hockey-Reference's award voting pages (plain HTML, no API).

Hockey-Reference sometimes hides tables inside `<!-- -->` comments to block
naive scrapers/pandas.read_html (ENDPOINTS.md notes this varies by year/page).
Fix: delete the literal "<!--"/"-->" markers before parsing -- a no-op when a
page doesn't use them, and unwraps the table when it does.

Columns vary by award (Vezina has goalie stats, Hart has a Point Shares
group, etc.) -- rather than hand-enumerating every possible data-stat across
six awards, the common voting columns (place/player/age/team/pos/votes/vote%)
are promoted to typed fields and everything else is kept, losslessly, as a
JSON object in `extra`.
"""
from __future__ import annotations

import html as html_lib
import json
import re
from pathlib import Path

from tqdm import tqdm

from ..raw_io import read_gz_text
from ..writer import write_parquet

AWARDS = ["hart", "byng", "vezina", "calder", "norris", "selke"]

_TAG_RE = re.compile(r"<[^>]+>")
_CELL_RE = re.compile(r'<td[^>]*data-stat="([^"]+)"[^>]*>(.*?)</td>', re.S)
_ROW_RE = re.compile(r"<tr[^>]*>.*?</tr>", re.S)

_PROMOTED = {"place", "player", "age", "team_id", "pos", "votes", "pct_of_vote"}


def award_html_path(year: int, raw_root: Path) -> Path:
    return raw_root / "hockey_reference" / "awards" / f"voting_{year}.html.gz"


def _clean_cell(raw: str) -> str:
    return html_lib.unescape(_TAG_RE.sub("", raw)).strip()


def _table_block(html_text: str, table_id: str) -> str | None:
    m = re.search(rf'<table[^>]*id="{table_id}".*?</table>', html_text, re.S)
    return m.group(0) if m else None


def _parse_table(html_text: str, award: str) -> list[dict]:
    block = _table_block(html_text, f"{award}_stats")
    if block is None:
        return []
    rows = []
    for row_html in _ROW_RE.findall(block):
        cells = {stat: _clean_cell(text) for stat, text in _CELL_RE.findall(row_html)}
        if not cells:
            continue  # header/over_header rows use <th>, never match _CELL_RE
        rows.append(cells)
    return rows


def _flatten_row(award: str, year: int, cells: dict) -> dict:
    extra = {k: v for k, v in cells.items() if k not in _PROMOTED}
    return {
        "award": award,
        "season_award_year": year,
        "place": cells.get("place"),
        "player": cells.get("player"),
        "age": cells.get("age"),
        "team_abbrev": cells.get("team_id"),
        "pos": cells.get("pos"),
        "votes": cells.get("votes"),
        "pct_of_vote": cells.get("pct_of_vote"),
        "extra": json.dumps(extra, ensure_ascii=False) if extra else None,
    }


def build_award_votes(raw_root: Path, clean_root: Path, award_years: list[int]) -> int:
    rows = []
    for year in tqdm(award_years, desc="award_votes"):
        html_text = read_gz_text(award_html_path(year, raw_root))
        if not html_text:
            continue
        html_text = html_text.replace("<!--", "").replace("-->", "")
        for award in AWARDS:
            for cells in _parse_table(html_text, award):
                rows.append(_flatten_row(award, year, cells))

    out = clean_root / "award_votes" / "data.parquet"
    return write_parquet(rows, out)
