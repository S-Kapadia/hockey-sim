# hockey-sim

A sim-only hockey league game calibrated against real NHL data —
play out seasons, trades, drafts, and careers with model parameters fit from actual
play-by-play, shot, and roster data rather than hand-tuned ratings.

This repo is a monorepo: `tooling/scrape` downloads and caches raw source data,
`tooling/fits` fits Reality DB parameters, and the Java engine in `engine/`
builds fictional leagues and simulates games and seasons. `tooling/calibration`,
`api/`, and `web/` are future work.

## Running the season simulator

Build the CLI distribution from `engine/`:

```powershell
.\gradlew.bat :cli:installDist
```

Create a league save and run its temporary 84-game season (1,344 games):

```powershell
.\cli\build\install\cli\bin\cli.bat create league --seed 42 --out ..\season-42.sqlite --params ..\params
.\cli\build\install\cli\bin\cli.bat simulate season ..\season-42.sqlite --params ..\params
```

`simulate season` prints the calibration table, deployment and shift summaries,
scoring leaders, standings, and a SHA-256 digest of the result. Add
`--report-only` to print the same report while skipping the throwing calibration
gate; the season is still simulated and saved. For a fresh CLI install and
seeded report-only run with the source commit and digest in its log, use
`engine/run-fresh-season.ps1`.

The longer tagged calibration report is separate from `build`:

```powershell
.\gradlew.bat :core:calibrationReport
```

Routine `build` runs a roughly 50-game smoke test with loose plausibility gates.

## Running the scraper

See `tooling/scrape/README.md` for setup and CLI usage. In short:

```bash
cd tooling/scrape
pip install -e ".[dev]"
scrape verify      # fetch one sample from every source, write ENDPOINTS.md
scrape all         # populate data/raw/ for the full scope (resumable)
scrape coverage    # report what's missing
```

Shot and game-level data is sourced from [MoneyPuck.com](https://moneypuck.com/data.htm)
(free for non-commercial use, credit required). Play-by-play, boxscores, rosters,
prospects, player bios, and draft data come from the NHL's public web/stats APIs.
Award voting history comes from [Hockey-Reference.com](https://www.hockey-reference.com/).
