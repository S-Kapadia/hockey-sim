package com.hockeysim.engine.sim;

import java.util.Map;

/** Extended per-game goalie components; rate statistics are derived from these counts. */
public record GoalieGameComponents(int wins, int losses, int overtimeLosses,
        Map<String, Integer> savesByDangerTier, Map<String, Integer> shotsByDangerTier,
        Map<String, Integer> savesByZone, Map<String, Integer> shotsByZone) {
    public GoalieGameComponents {
        savesByDangerTier = Map.copyOf(savesByDangerTier);
        shotsByDangerTier = Map.copyOf(shotsByDangerTier);
        savesByZone = Map.copyOf(savesByZone);
        shotsByZone = Map.copyOf(shotsByZone);
    }
    public static GoalieGameComponents empty() {
        return new GoalieGameComponents(0, 0, 0, Map.of(), Map.of(), Map.of(), Map.of());
    }
}
