# D2d conference/division alignment report (2026-27)

Generated 2026-12-16T03:07:35.380070+00:00. Standings as of 2026-12-16T02:30:45Z.
Source: data/raw/nhl_web/standings/now.json.gz (live /v1/standings/now pull).
Doc 01 assumption to verify: 32 teams, 2 conferences, 4 divisions (01-vision-and-scope.md).

## Checks

| Check | Actual | Expected | OK? |
|---|---|---|---|
| Team count | 32 | 32 | yes |
| Conference count | 2 | 2 | yes |
| Division count | 4 | 4 | yes |
| 2 divisions per conference | - | - | yes |
| Every division has 8 teams | - | - | yes |

**Overall: CONFIRMED -- 01's assumption matches the live 2026-27 alignment exactly.**

## Division rosters

**Atlantic** (8): BOS, BUF, DET, FLA, MTL, OTT, TBL, TOR

**Central** (8): CHI, COL, DAL, MIN, NSH, STL, UTA, WPG

**Metropolitan** (8): CAR, CBJ, NJD, NYI, NYR, PHI, PIT, WSH

**Pacific** (8): ANA, CGY, EDM, LAK, SEA, SJS, VAN, VGK

## Limitations

- Single live snapshot, not re-verified against a second pull -- standings/alignment metadata
  (as opposed to win/loss records, which change constantly) is not expected to change mid-season,
  but a realignment announced after this pull wouldn't be caught.
