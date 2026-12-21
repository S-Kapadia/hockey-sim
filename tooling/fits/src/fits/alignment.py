"""D2d item 5: verify 01's "current conference and division alignment, verify
at build" quick decision against a live snapshot.

Reads the raw `/v1/standings/now` response cached at
data/raw/nhl_web/standings/now.json.gz (one small, targeted pull -- see
scrape's new standings.py source module and ENDPOINTS.md; not part of the
bulk `scrape all` run, fetched once for this verification).

Run: python -m fits.alignment
Writes params/fitted/conference_divisions_2026-27.json and docs/reports/d2d-alignment.md.
"""
from __future__ import annotations

import gzip
import json
from datetime import datetime, timezone

from . import config

STANDINGS_PATH = config.DEFAULT_RAW_ROOT / "nhl_web" / "standings" / "now.json.gz"


def _default(field) -> str | None:
    return field.get("default") if isinstance(field, dict) else field


def read_standings() -> dict:
    with gzip.open(STANDINGS_PATH, "rb") as f:
        return json.loads(f.read())


def compute_all() -> dict:
    raw = read_standings()
    teams = []
    for row in raw["standings"]:
        teams.append({
            "team": _default(row.get("teamAbbrev")),
            "conference": row.get("conferenceName"),
            "conference_abbrev": row.get("conferenceAbbrev"),
            "division": row.get("divisionName"),
            "division_abbrev": row.get("divisionAbbrev"),
        })
    teams.sort(key=lambda t: (t["conference"] or "", t["division"] or "", t["team"] or ""))

    conferences = sorted({t["conference"] for t in teams if t["conference"]})
    divisions_by_conf: dict[str, set[str]] = {}
    teams_by_division: dict[str, list[str]] = {}
    for t in teams:
        divisions_by_conf.setdefault(t["conference"], set()).add(t["division"])
        teams_by_division.setdefault(t["division"], []).append(t["team"])

    expected_conferences, expected_divisions, expected_teams_per_division = 2, 4, 8
    checks = {
        "n_teams": {"actual": len(teams), "expected": 32, "ok": len(teams) == 32},
        "n_conferences": {"actual": len(conferences), "expected": expected_conferences,
                          "ok": len(conferences) == expected_conferences},
        "n_divisions": {"actual": sum(len(v) for v in divisions_by_conf.values()), "expected": expected_divisions,
                        "ok": sum(len(v) for v in divisions_by_conf.values()) == expected_divisions},
        "divisions_evenly_split_2_per_conference": all(len(v) == 2 for v in divisions_by_conf.values()),
        "all_divisions_have_8_teams": all(len(v) == expected_teams_per_division for v in teams_by_division.values()),
    }
    checks["all_pass"] = all(
        v["ok"] if isinstance(v, dict) else v for v in checks.values()
    )

    return {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "standings_as_of": raw.get("standingsDateTimeUtc"),
        "source": "data/raw/nhl_web/standings/now.json.gz (live /v1/standings/now pull)",
        "doc_01_assumption": "32 teams, 2 conferences, 4 divisions (01-vision-and-scope.md)",
        "checks": checks,
        "teams": teams,
        "teams_by_division": {d: sorted(v) for d, v in teams_by_division.items()},
    }


def write_json(data: dict) -> None:
    out = config.PARAMS_DIR / "conference_divisions_2026-27.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, default=str)


def write_report(data: dict) -> None:
    c = data["checks"]
    lines = [
        "# D2d conference/division alignment report (2026-27)",
        "",
        f"Generated {data['generated_at']}. Standings as of {data['standings_as_of']}.",
        f"Source: {data['source']}.",
        f"Doc 01 assumption to verify: {data['doc_01_assumption']}.",
        "",
        "## Checks",
        "",
        "| Check | Actual | Expected | OK? |",
        "|---|---|---|---|",
        f"| Team count | {c['n_teams']['actual']} | {c['n_teams']['expected']} | {'yes' if c['n_teams']['ok'] else '**NO**'} |",
        f"| Conference count | {c['n_conferences']['actual']} | {c['n_conferences']['expected']} | "
        f"{'yes' if c['n_conferences']['ok'] else '**NO**'} |",
        f"| Division count | {c['n_divisions']['actual']} | {c['n_divisions']['expected']} | "
        f"{'yes' if c['n_divisions']['ok'] else '**NO**'} |",
        f"| 2 divisions per conference | - | - | {'yes' if c['divisions_evenly_split_2_per_conference'] else '**NO**'} |",
        f"| Every division has 8 teams | - | - | {'yes' if c['all_divisions_have_8_teams'] else '**NO**'} |",
        "",
    ]
    overall = (
        "CONFIRMED -- 01's assumption matches the live 2026-27 alignment exactly."
        if c["all_pass"] else "MISMATCH -- see above, 01 needs updating."
    )
    lines += [
        f"**Overall: {overall}**",
        "",
        "## Division rosters",
        "",
    ]
    for division, teams in sorted(data["teams_by_division"].items()):
        lines.append(f"**{division}** ({len(teams)}): {', '.join(teams)}")
        lines.append("")

    lines += [
        "## Limitations",
        "",
        "- Single live snapshot, not re-verified against a second pull -- standings/alignment metadata",
        "  (as opposed to win/loss records, which change constantly) is not expected to change mid-season,",
        "  but a realignment announced after this pull wouldn't be caught.",
    ]
    out = config.REPORTS_DIR / "d2d-alignment.md"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")


def main() -> None:
    data = compute_all()
    write_json(data)
    write_report(data)
    status = "CONFIRMED" if data["checks"]["all_pass"] else "MISMATCH"
    print(f"alignment: {status}, wrote params/fitted/conference_divisions_2026-27.json "
          "and docs/reports/d2d-alignment.md")


if __name__ == "__main__":
    main()
