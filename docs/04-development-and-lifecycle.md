# 04 Development and Lifecycle

Reads: ratings, traits, PlayerSeasonStats, Coach, Line/TOI, teammates. Writes: rating history, Injury, retirement status, morale, archetype blend.

## Development formula
Applied each offseason, plus one small mid-season tick in January (mostly young players; aging decline stays offseason). Mechanical, no AI. Applied per rating group, each moving toward its own group ceiling (02).

```
delta = age_curve(age, position, archetype, bloom_timing)
      + work_ethic_term
      + coach_development_term
      + mentorship_term
      + ice_time_term
      + level_fit_term
      + performance_feedback_term
      + noise
      (+ rare jump or collapse event)
```

- Growth shrinks as a rating group approaches its ceiling.
- **Mentorship**: high-leadership vets on the same team, stronger when they play the same position.
- **Ice time**: minutes drive growth. Scratches give nothing. Rebuilding teams and youth-friendly coaches give young players more minutes.
- **Performance feedback**: last season's actual results vs expected, small and capped so a lucky shooting season cannot snowball.
- **Noise**: random variation each year, plus rare big jumps or collapses.

## Level fit
Development speed depends on how well a player's OVR matches the level he plays at (NHL, AHL, JR, NCAA, EUR each have a reference level).

| Situation | Example | Effect |
|---|---|---|
| Overmatched | 47 OVR called up, scratched or 6 minutes a night | Slowed development, morale hit |
| Well matched | 56 OVR playing real 4th or 3rd line minutes | Fastest development |
| Dominating | 60 OVR left in junior | Diminishing returns, stagnates |

- **Rushed and cooked**: overmatched + low minutes + morale drop stalls growth.
- **Held too long**: dominating a lower league flattens growth.
- The AHL step (05) is the middle ground for 20-year-olds too good for junior but not NHL-ready.
- Softened by youth-friendly coach deployment bias and mentorship.
- A mismanaged player can still recover later with real minutes elsewhere, as long as his ceilings are real.

## Archetype drift
Each offseason, compute fit of current ratings to each archetype profile. The blend moves toward that target at a rate set by Adaptability (02). Tendencies drift with it.

## Aging
- Separate curves by position. Forwards peak earliest, D slightly later, goalies latest (about 27 to 31) with sharp decline after 33.
- By rating group: skating declines first, shooting and physical hold through the late 20s, hockey sense and poise can improve into the 30s.
- Work ethic slows decline.
- Curves fitted with the delta method on real careers (11).

## Injuries
- Per-game hazard = base x physical play x age x injury_prone.
- Injury types and durations from real distributions (day-to-day up to season-ending). Goalies weighted toward groin and hip.
- **Career-ending injuries**: rare, more likely with age and proneness.
- **Never the same**: permanent rating hit without retirement. Raises injury proneness.
- Injuries in the Olympics carry back to the club.

## Morale
See 02. Updated weekly and at season end. Overmatched rookies take a morale hit.

## Retirement
Probability each offseason from age, decline, injuries, and whether any team offers a contract. Career-ending injuries force retirement.
- Unsigned free agents stay in the FA pool all season and only decide at the offseason Retirements phase. Each season spent unsigned sharply raises the chance they retire; a full season unsigned almost always ends a career.
On retirement:
- HoF check (10)
- Retired number check (07)
- Coach pipeline check (08)
- Ceilings revealed ("what could have been")

## Calibration targets
- Rookie OVR distribution (most rookies 55 to 64, Calder-level 75+).
- Age at which players reach each OVR tier.
- Share of first-round picks who become regulars, stars, busts.
