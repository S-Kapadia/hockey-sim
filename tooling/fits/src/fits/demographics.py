"""D2d item 1: demographics -- nationality share, height/weight by position,
birth month distribution, handedness by position and nationality, name and
birthplace tables per country (02's "Demographics" section, feeds 02 and 05).

Population: every player rostered in a *completed* season (2019-20 through
2025-26) -- counted once per season he was rostered (regardless of how many
teams, e.g. after a trade), joined to his bio from the `players` landing-page
table. This deliberately excludes draft-only prospects who never reached an
NHL roster (they'd skew height/weight/nationality toward junior/EUR leagues
we're not modeling here) and the still-in-progress 2026-27 season.

Run: python -m fits.demographics
Writes params/fitted/demographics.json and docs/reports/d2d-demographics.md.
"""
from __future__ import annotations

import json
from collections import Counter, defaultdict
from datetime import datetime, timezone

from . import config
from ._dbutil import open_con
from .base_rates import agg

SEASONS = config.SEASONS
SEASONS_SQL = "(" + ",".join(f"'{s}'" for s in SEASONS) + ")"

MIN_COUNTRY_N_FOR_HANDEDNESS = 30
TOP_N_COUNTRIES_IN_REPORT = 15
MAX_NAMES_PER_COUNTRY = 50
MAX_BIRTHPLACES_PER_COUNTRY = 100


def build_population_view(con) -> None:
    con.execute(f"""
        CREATE TEMP VIEW roster_pop AS
        SELECT DISTINCT season, player_id FROM rosters WHERE season IN {SEASONS_SQL}
    """)
    con.execute("""
        CREATE TEMP VIEW pop AS
        SELECT rp.season, p.*
        FROM roster_pop rp JOIN players p ON p.player_id = rp.player_id
    """)


def nationality_share(con) -> dict:
    rows = con.execute("""
        SELECT season, birth_country, COUNT(*) AS n,
            SUM(COUNT(*)) OVER (PARTITION BY season) AS total
        FROM pop WHERE birth_country IS NOT NULL
        GROUP BY 1, 2
    """).fetchall()
    return agg([(s, c, n, t) for s, c, n, t in rows], min_den=50)


def height_weight_by_position(con) -> dict:
    h_rows = con.execute("""
        SELECT season, position, SUM(height_in_centimeters) AS h_sum, COUNT(height_in_centimeters) AS h_n
        FROM pop WHERE position IS NOT NULL AND height_in_centimeters IS NOT NULL
        GROUP BY 1, 2
    """).fetchall()
    w_rows = con.execute("""
        SELECT season, position, SUM(weight_in_kilograms) AS w_sum, COUNT(weight_in_kilograms) AS w_n
        FROM pop WHERE position IS NOT NULL AND weight_in_kilograms IS NOT NULL
        GROUP BY 1, 2
    """).fetchall()
    return {
        "height_cm_mean": agg([(s, p, h, n) for s, p, h, n in h_rows], min_den=20),
        "weight_kg_mean": agg([(s, p, w, n) for s, p, w, n in w_rows], min_den=20),
    }


def birth_month_distribution(con) -> dict:
    rows = con.execute("""
        SELECT season, EXTRACT(MONTH FROM CAST(birth_date AS DATE)) AS month, COUNT(*) AS n,
            SUM(COUNT(*)) OVER (PARTITION BY season) AS total
        FROM pop WHERE birth_date IS NOT NULL
        GROUP BY 1, 2
    """).fetchall()
    return agg([(s, int(m), n, t) for s, m, n, t in rows], min_den=50)


def handedness_by_position(con) -> dict:
    skater_rows = con.execute("""
        SELECT season, position, SUM(CASE WHEN shoots_catches = 'L' THEN 1 ELSE 0 END) AS left_n, COUNT(*) AS total
        FROM pop WHERE position != 'G' AND shoots_catches IS NOT NULL
        GROUP BY 1, 2
    """).fetchall()
    goalie_rows = con.execute("""
        SELECT season, SUM(CASE WHEN shoots_catches = 'R' THEN 1 ELSE 0 END) AS right_catch, COUNT(*) AS total
        FROM pop WHERE position = 'G' AND shoots_catches IS NOT NULL
        GROUP BY 1
    """).fetchall()
    return {
        "skater_shoots_left_share_by_position": agg([(s, p, n, t) for s, p, n, t in skater_rows], min_den=20),
        "goalie_catches_right_share": agg([(s, n, t) for s, n, t in goalie_rows], min_den=20),
    }


def handedness_by_nationality(con) -> dict:
    """Pooled across the whole window (not per-season): most individual
    countries have too few NHL players per single season to split further
    without the range collapsing to noise. Skaters only -- goalie catching
    hand is treated separately above as a rare individual trait, not a
    nationality effect (02)."""
    rows = con.execute("""
        SELECT birth_country, SUM(CASE WHEN shoots_catches = 'L' THEN 1 ELSE 0 END) AS left_n, COUNT(*) AS total
        FROM (SELECT DISTINCT player_id, birth_country, position, shoots_catches FROM pop)
        WHERE position != 'G' AND shoots_catches IS NOT NULL AND birth_country IS NOT NULL
        GROUP BY 1
    """).fetchall()
    out = {}
    for country, left_n, total in rows:
        if total < MIN_COUNTRY_N_FOR_HANDEDNESS:
            continue
        out[country] = {"shoots_left_share": round(left_n / total, 4), "n": total}
    return out


def name_and_birthplace_tables(con) -> dict:
    rows = con.execute("""
        SELECT DISTINCT player_id, birth_country, first_name, last_name, birth_city, birth_state_province
        FROM pop WHERE birth_country IS NOT NULL
    """).fetchall()
    first_names: dict[str, Counter] = defaultdict(Counter)
    last_names: dict[str, Counter] = defaultdict(Counter)
    birthplaces: dict[str, Counter] = defaultdict(Counter)
    totals: Counter = Counter()
    for _pid, country, first, last, city, state in rows:
        totals[country] += 1
        if first:
            first_names[country][first] += 1
        if last:
            last_names[country][last] += 1
        if city or state:
            birthplaces[country][(city, state)] += 1

    out = {}
    for country in totals:
        out[country] = {
            "n_players": totals[country],
            "first_names": [{"name": n, "count": c} for n, c in first_names[country].most_common(MAX_NAMES_PER_COUNTRY)],
            "last_names": [{"name": n, "count": c} for n, c in last_names[country].most_common(MAX_NAMES_PER_COUNTRY)],
            "birthplaces": [
                {"city": city, "state_province": state, "count": c}
                for (city, state), c in birthplaces[country].most_common(MAX_BIRTHPLACES_PER_COUNTRY)
            ],
        }
    return out


def compute_all() -> dict:
    con = open_con(["players", "rosters"])
    build_population_view(con)
    n_players = con.execute("SELECT COUNT(DISTINCT player_id) FROM pop").fetchone()[0]
    out = {
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "seasons": SEASONS,
        "scope": "players rostered in a completed season (2019-20 to 2025-26); 2026-27 excluded",
        "n_distinct_players": n_players,
        "nationality_share": nationality_share(con),
        "height_weight_by_position": height_weight_by_position(con),
        "birth_month_distribution": birth_month_distribution(con),
        "handedness_by_position": handedness_by_position(con),
        "handedness_by_nationality_pooled": handedness_by_nationality(con),
        "names_and_birthplaces_by_country": name_and_birthplace_tables(con),
    }
    con.close()
    return out


def write_json(data: dict) -> None:
    out = config.PARAMS_DIR / "demographics.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    with open(out, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2, default=str)


def _fmt(entry) -> str:
    if not entry or entry.get("central") is None:
        return "n/a"
    c = entry["central"]
    rng = entry.get("range")
    rng_s = f" (range {rng[0]:.3g}-{rng[1]:.3g})" if rng else ""
    return f"{c:.4g}{rng_s}"


MONTH_NAMES = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]


def write_report(data: dict) -> None:
    lines = [
        "# D2d demographics report",
        "",
        f"Generated {data['generated_at']}. Seasons: {', '.join(data['seasons'])}.",
        f"Population: {data['n_distinct_players']} distinct players rostered in a completed season.",
        "Every value is **central (pooled)** with a **range** = min-max of the per-season value, same",
        "convention as D2c. `n/a` means too little data to trust (see min-sample thresholds in `demographics.py`).",
        "",
        "## Nationality share (top 15 by pooled n, of rostered skaters+goalies)",
        "",
        "| Country | Share | NHL reference |",
        "|---|---|---|",
    ]
    nat = data["nationality_share"]
    ranked = sorted(nat.items(), key=lambda kv: -(kv[1]["n"] or 0))[:TOP_N_COUNTRIES_IN_REPORT]
    ref = {
        "CAN": "modern NHL ~43-44% Canadian",
        "USA": "modern NHL ~28-29% American",
        "SWE": "modern NHL ~8-9% Swedish",
        "RUS": "modern NHL ~5-6% Russian",
        "FIN": "modern NHL ~4-5% Finnish",
        "CZE": "modern NHL ~2-3% Czech",
    }
    for country, entry in ranked:
        lines.append(f"| {country} | {_fmt(entry)} | {ref.get(country, '-')} |")

    lines += [
        "",
        "## Height / weight by position",
        "",
        "| Position | Height (cm) | Weight (kg) |",
        "|---|---|---|",
    ]
    hw = data["height_weight_by_position"]
    for pos in ["C", "L", "R", "D", "G"]:
        h = hw["height_cm_mean"].get(pos)
        w = hw["weight_kg_mean"].get(pos)
        lines.append(f"| {pos} | {_fmt(h)} | {_fmt(w)} |")
    lines.append("")
    lines.append("_Reference: modern NHL skaters average roughly 185-186cm / 90-92kg; goalies run a little taller._")

    lines += [
        "",
        "## Birth month distribution (relative age effect cross-check)",
        "",
        "| Month | Share |",
        "|---|---|",
    ]
    bm = data["birth_month_distribution"]
    for m in range(1, 13):
        entry = bm.get(str(m))
        lines.append(f"| {MONTH_NAMES[m - 1]} | {_fmt(entry)} |")
    lines.append("")
    lines.append(
        "_Reference: minor hockey's Jan 1 age-class cutoff produces a well-documented relative age effect --"
        " players born Jan-Mar are historically over-represented versus Oct-Dec._"
    )

    lines += [
        "",
        "## Handedness by position",
        "",
        "| Position | Shoots left (share) |",
        "|---|---|",
    ]
    hbp = data["handedness_by_position"]["skater_shoots_left_share_by_position"]
    for pos in ["C", "L", "R", "D"]:
        lines.append(f"| {pos} | {_fmt(hbp.get(pos))} |")
    goalie_catch = data["handedness_by_position"]["goalie_catches_right_share"]
    lines.append("")
    lines.append(f"Goalies catching right (the rare hand per 02): {_fmt(goalie_catch.get('all'))}")

    lines += [
        "",
        "## Handedness by nationality (skaters, pooled across all seasons, shoots-left share)",
        "",
        f"Countries with fewer than {MIN_COUNTRY_N_FOR_HANDEDNESS} distinct players in the window are omitted (too noisy).",
        "",
        "| Country | Shoots left | n |",
        "|---|---|---|",
    ]
    hbn = data["handedness_by_nationality_pooled"]
    for country, entry in sorted(hbn.items(), key=lambda kv: -kv[1]["n"]):
        lines.append(f"| {country} | {entry['shoots_left_share']:.3f} | {entry['n']} |")

    lines += [
        "",
        "## Names and birthplaces",
        "",
        f"Per-country first/last name frequency tables (top {MAX_NAMES_PER_COUNTRY}) and birthplace "
        f"(city, state/province) frequency tables (top {MAX_BIRTHPLACES_PER_COUNTRY}) are in the JSON "
        "only (`names_and_birthplaces_by_country`) -- too large for a report table. Intended for 02's "
        "generation pipeline to sample fictional players' names and birthplaces by nationality.",
        "",
        f"Countries covered: {len(data['names_and_birthplaces_by_country'])}.",
        "",
        "## Limitations",
        "",
        "- Population is *rostered* players only (appeared on an NHL roster in a completed season) -- this",
        "  is the right population for 02/05's fictional-player generation, but it means draft picks who",
        "  never made the NHL contribute nothing here (they're covered separately by 05's draft/prospect fits).",
        "- `birth_country` and `shoots_catches` come straight from each player's NHL landing page; no",
        "  independent cross-check source exists for either, unlike base rates' MoneyPuck-vs-pbp checks.",
    ]
    out = config.REPORTS_DIR / "d2d-demographics.md"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> None:
    data = compute_all()
    write_json(data)
    write_report(data)
    print(f"demographics: {data['n_distinct_players']} players, wrote params/fitted/demographics.json "
          f"and docs/reports/d2d-demographics.md")


if __name__ == "__main__":
    main()
