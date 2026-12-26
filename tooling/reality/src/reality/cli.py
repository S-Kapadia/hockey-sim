"""`reality` CLI: raw -> clean Parquet -> DuckDB views -> validation report.
No network access anywhere in this package -- it only reads tooling/scrape's
already-cached data/raw/.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path
from typing import Optional

import typer

for _stream in (sys.stdout, sys.stderr):
    if hasattr(_stream, "reconfigure"):
        _stream.reconfigure(encoding="utf-8", errors="replace")

from . import config
from . import db as db_mod
from . import validate as validate_mod
from .scoring_targets import calculate_scoring_targets
from .build.awards import build_award_votes
from .build.boxscore import build_boxscores
from .build.drafts import build_draft_picks
from .build.events import build_events
from .build.games import build_games
from .build.moneypuck import build_moneypuck_gamelevel, build_moneypuck_seasonsummary, build_moneypuck_shots
from .build.players import build_players
from .build.rosters import build_rosters
from .build.shifts import build_shifts

app = typer.Typer(help="hockey-sim Reality DB builder", no_args_is_help=True)

RAW_ROOT_OPT = typer.Option(str(config.DEFAULT_RAW_ROOT), "--raw-root")
CLEAN_ROOT_OPT = typer.Option(str(config.DEFAULT_CLEAN_ROOT), "--clean-root")
DB_PATH_OPT = typer.Option(str(config.DEFAULT_DB_PATH), "--db-path")


@app.command()
def build(raw_root: str = RAW_ROOT_OPT, clean_root: str = CLEAN_ROOT_OPT) -> None:
    """Raw data/raw/ -> clean Parquet tables under data/clean/."""
    raw = Path(raw_root)
    clean = Path(clean_root)

    # Games/events/shifts/boxscores are only in scope for completed seasons --
    # 2026-27 (CURRENT_SEASON) is rosters/prospects/players only (see
    # scrape's cli.rosters() docstring; the scraper never fetched game data
    # for it in the first place).
    completed = config.SEASONS

    typer.echo("-- games --")
    build_games(raw, clean, completed)
    typer.echo("-- events --")
    build_events(raw, clean, completed)
    typer.echo("-- shifts --")
    build_shifts(raw, clean, completed)
    typer.echo("-- boxscores (player_game_stats, goalie_game_stats) --")
    build_boxscores(raw, clean, completed)
    typer.echo("-- rosters (all seasons incl. 2026-27) --")
    build_rosters(raw, clean, config.ALL_SEASONS)
    typer.echo("-- players (bios, every cached landing page) --")
    n = build_players(raw, clean)
    typer.echo(f"players: {n} rows")
    typer.echo("-- draft_picks --")
    n = build_draft_picks(raw, clean, config.DRAFT_YEARS)
    typer.echo(f"draft_picks: {n} rows")
    typer.echo("-- award_votes --")
    n = build_award_votes(raw, clean, config.AWARD_YEARS)
    typer.echo(f"award_votes: {n} rows")
    typer.echo("-- moneypuck_shots (all seasons incl. 2026-27 partial) --")
    build_moneypuck_shots(raw, clean, config.ALL_SEASONS)
    typer.echo("-- moneypuck_gamelevel_{skaters,goalies,lines} --")
    build_moneypuck_gamelevel(raw, clean, config.ALL_SEASONS)
    typer.echo("-- moneypuck_seasonsummary_{skaters,goalies} (regular season) --")
    build_moneypuck_seasonsummary(raw, clean, config.ALL_SEASONS)
    typer.echo("build: done")


@app.command(name="db")
def db_cmd(clean_root: str = CLEAN_ROOT_OPT, db_path: str = DB_PATH_OPT) -> None:
    """(Re)create the DuckDB views over data/clean/."""
    con = db_mod.connect(Path(db_path), Path(clean_root))
    tables = db_mod.create_views(con, Path(clean_root))
    typer.echo(f"views created: {tables}")
    con.close()


@app.command()
def validate(
    clean_root: str = CLEAN_ROOT_OPT,
    db_path: str = DB_PATH_OPT,
    json_out: Optional[str] = typer.Option(None, "--json-out", help="Write the full report as JSON to this path"),
) -> None:
    """D2b: validation report (row counts, goal/shot cross-checks, orphans, dupes)."""
    con = db_mod.connect(Path(db_path), Path(clean_root))
    report = validate_mod.full_report(con)
    con.close()

    typer.echo("== row counts ==")
    for t, n in report["row_counts"].items():
        typer.echo(f"  {t}: {n:,}")

    typer.echo("\n== game counts per season ==")
    for row in report["game_counts_per_season"]:
        typer.echo(f"  {row['season']}: {row['regular']} regular, {row['playoffs']} playoffs")

    bvp = report["box_score_vs_pbp_goals"]
    typer.echo(f"\n== box score goals vs pbp goals: {len(bvp['mismatches'])}/{bvp['checked']} games mismatch ==")
    if bvp["mismatches_by_period_type"]:
        typer.echo(f"  by last_period_type: {bvp['mismatches_by_period_type']}")
    for m in bvp["mismatches"][:15]:
        typer.echo(f"  {m}")

    typer.echo("\n== moneypuck shots vs pbp unblocked shot attempts, per season ==")
    for row in report["moneypuck_shots_vs_pbp_shots"]:
        typer.echo(f"  {row}")

    typer.echo("\n== orphan player ids (referenced but not in players table) ==")
    for row in report["orphan_player_ids"]:
        typer.echo(f"  {row}")

    typer.echo("\n== duplicate rows ==")
    for row in report["duplicate_rows"]:
        typer.echo(f"  {row}")

    if json_out:
        Path(json_out).write_text(json.dumps(report, indent=2, default=str), encoding="utf-8")
        typer.echo(f"\nfull report written to {json_out}")


@app.command(name="all")
def run_all(raw_root: str = RAW_ROOT_OPT, clean_root: str = CLEAN_ROOT_OPT, db_path: str = DB_PATH_OPT) -> None:
    build(raw_root=raw_root, clean_root=clean_root)
    db_cmd(clean_root=clean_root, db_path=db_path)
    validate(clean_root=clean_root, db_path=db_path, json_out=None)


@app.command(name="scoring-targets")
def scoring_targets(clean_root: str = CLEAN_ROOT_OPT, db_path: str = DB_PATH_OPT) -> None:
    """D3 report-only F/D production targets, normalized to 84 regular-season games."""
    con = db_mod.connect(Path(db_path), Path(clean_root))
    targets = calculate_scoring_targets(con)
    con.close()
    typer.echo(f"Regular seasons: {', '.join(targets['seasons'])}")
    for position, label in (("forward", "Forwards"), ("defense", "Defense")):
        typer.echo(f"{label} goals/84: {targets[f'{position}_goals_per_84']}")
        typer.echo(f"{label} assists/84: {targets[f'{position}_assists_per_84']}")
    typer.echo(f"Forward 50-goal scorers/season: {targets['forward_50_goal_scorers']}")
    typer.echo(f"Assists per goal: {targets['assists_per_goal']}")
    typer.echo(f"Plus/minus leaders/84: {targets['plus_minus_leaders_per_84']}")


if __name__ == "__main__":
    app()
