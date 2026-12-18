package com.hockeysim.engine.generate;

import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

public final class GoalieZoneWeaknessSampler {
    private static final List<String> ZONES =
        List.of("glove_high", "glove_low", "blocker_high", "blocker_low", "five_hole");

    private GoalieZoneWeaknessSampler() {}

    // 02a: "Save zone weaknesses are random per goalie, not set by archetype."
    public static Map<String, Integer> sample(RandomGenerator rng) {
        int weakIndex = rng.nextInt(ZONES.size());
        int strongIndex;
        do {
            strongIndex = rng.nextInt(ZONES.size());
        } while (strongIndex == weakIndex);

        Map<String, Integer> deltas = new java.util.LinkedHashMap<>();
        for (int i = 0; i < ZONES.size(); i++) {
            deltas.put(ZONES.get(i), i == weakIndex ? -15 : (i == strongIndex ? 15 : 0));
        }
        return Map.copyOf(deltas);
    }
}
