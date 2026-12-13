# 02a Archetype Shape Profiles

Companion to 02 (player model). Archetype definitions and frequencies live in 02. Living reference doc: "Hockey Sim: Archetypes Reference" (https://claude.ai/artifact/YMdZNiJaHGzLEeNYBF8hR8).

## Quality vs shape
- Quality = the player's overall level. Shape = strengths and weaknesses relative to that level. Archetypes define shape only.
- Generation: pick a quality level, apply the (blended) archetype shape, add per-player noise.
- Shapes are set per rating group, with notes on which single ratings peak.

| Mark | Meaning |
|---|---|
| +++ | Standout strength |
| ++ | Clear strength |
| + | Slight strength |
| 0 | At his own level |
| - | Slight weakness |
| -- | Clear weakness |
| --- | Major hole |

## Forwards (faceoffs for C only)
| Archetype | Skate | Puck | Pass | Shoot | Off Sense | Defend | Physical | Faceoffs | Notes |
|---|---|---|---|---|---|---|---|---|---|
| Dynamic Playmaker | +++ | +++ | ++ | + | ++ | -- | -- | 0 | Speed and acceleration peak |
| Cerebral Playmaker | 0 | ++ | +++ | 0 | +++ | 0 | - | + | Vision and poise peak |
| Sniper | + | + | - | +++ | ++ | -- | 0 | - | Release and wrist shot peak |
| Power Forward | 0 | + | 0 | ++ | + | 0 | +++ | 0 | Strength, puck protection |
| Elite Two-Way | + | + | + | + | ++ | +++ | 0 | ++ | Defensive positioning peak |
| Matchup Forward | 0 | 0 | - | -- | - | +++ | + | +++ | Gap control, stick checking |
| Net-Front Grinder | -- | ++ | - | + | 0 | - | +++ | 0 | Hand-eye, puck protection |
| Grinder | 0 | - | -- | -- | -- | + | +++ | + | Body checking high |
| Speed Checker | +++ | 0 | - | - | 0 | ++ | + | 0 | Speed and stamina peak |
| Agitator | + | 0 | 0 | 0 | 0 | 0 | ++ | 0 | Body checking high |
| Enforcer | --- | --- | --- | -- | --- | - | +++ | - | Fighting and strength peak |

## Defence
| Archetype | Skate | Puck | Pass | Shoot | Off Sense | Defend | Blocking | Physical | Notes |
|---|---|---|---|---|---|---|---|---|---|
| Offensive Rover | +++ | +++ | ++ | + | +++ | -- | -- | -- | Agility peak |
| Puck-Mover | ++ | + | +++ | 0 | + | 0 | - | - | Vision and gap control |
| Point Shooter | 0 | 0 | + | +++ | ++ | - | + | 0 | Slap shot power and accuracy peak |
| Two-Way D | + | + | + | + | + | ++ | + | 0 | Balanced, no holes |
| Shutdown D | + | 0 | 0 | -- | - | +++ | ++ | + | Gap control, stick checking peak |
| Physical Stay-at-Home | -- | -- | -- | - | --- | + | +++ | +++ | Strength, body checking peak |

## Goalies
| Archetype | Positioning | Save Zones | Movement | Rebounds | Puck | Breakaway | Notes |
|---|---|---|---|---|---|---|---|
| Positional | +++ | 0 | -- | ++ | 0 | - | Tracking peak |
| Athletic | -- | + | +++ | - | 0 | ++ | Recovery peak |
| Hybrid | + | + | + | + | 0 | 0 | Balanced |

Save zone weaknesses are random per goalie, not set by archetype.
