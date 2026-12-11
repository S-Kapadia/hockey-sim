# hockey-sim

A sim-only hockey league game (ZenGM Hockey-style) calibrated against real NHL data —
play out seasons, trades, drafts, and careers with model parameters fit from actual
play-by-play, shot, and roster data rather than hand-tuned ratings.

This repo is a monorepo: `tooling/scrape` downloads and caches raw source data,
`tooling/fits`/`tooling/calibration` will turn that into model parameters, and
`engine`/`api`/`web`/`params` are placeholders for the simulation engine and app.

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
