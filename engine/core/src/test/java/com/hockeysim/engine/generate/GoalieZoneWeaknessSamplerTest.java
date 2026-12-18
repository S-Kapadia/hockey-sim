package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Map;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class GoalieZoneWeaknessSamplerTest {

    private static final java.util.List<String> ZONES =
        java.util.List.of("glove_high", "glove_low", "blocker_high", "blocker_low", "five_hole");

    @Test
    void exactlyOneZoneIsWeakAndADifferentOneIsStrong() {
        RandomGenerator rng = new java.util.SplittableRandom(3L);

        Map<String, Integer> deltas = GoalieZoneWeaknessSampler.sample(rng);

        long weakCount = ZONES.stream().filter(z -> deltas.get(z) == -15).count();
        long strongCount = ZONES.stream().filter(z -> deltas.get(z) == 15).count();
        long neutralCount = ZONES.stream().filter(z -> deltas.get(z) == 0).count();

        assertEquals(1, weakCount);
        assertEquals(1, strongCount);
        assertEquals(3, neutralCount);
    }

    @Test
    void theWeakAndStrongZonesAreNeverTheSame() {
        RandomGenerator rng = new java.util.SplittableRandom(9L);
        for (int i = 0; i < 50; i++) {
            Map<String, Integer> deltas = GoalieZoneWeaknessSampler.sample(rng);
            String weak = ZONES.stream().filter(z -> deltas.get(z) == -15).findFirst().orElseThrow();
            String strong = ZONES.stream().filter(z -> deltas.get(z) == 15).findFirst().orElseThrow();
            assertNotEquals(weak, strong);
        }
    }
}
