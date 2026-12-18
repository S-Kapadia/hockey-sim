package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.Position;
import java.util.EnumSet;
import java.util.Set;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class SecondaryPositionSamplerTest {

    @Test
    void goaliesAlwaysGetNullSecondaryPosition() {
        RandomGenerator rng = new java.util.SplittableRandom(3L);
        for (int i = 0; i < 200; i++) {
            var secondary = SecondaryPositionSampler.sample(Position.G, rng);
            assertNull(secondary.position());
            assertTrue(secondary.familiarity() == 0.0);
        }
    }

    @Test
    void defensemenNeverGetDAsTheirOwnSecondaryPosition() {
        RandomGenerator rng = new java.util.SplittableRandom(5L);
        for (int i = 0; i < 500; i++) {
            var secondary = SecondaryPositionSampler.sample(Position.D, rng);
            assertFalse(secondary.position() == Position.D);
        }
    }

    @Test
    void centerAndWingerSecondariesAreOnlyEverCWingOrD() {
        RandomGenerator rng = new java.util.SplittableRandom(7L);
        Set<Position> allowed = EnumSet.of(Position.C, Position.LW, Position.RW, Position.D);

        for (Position primary : new Position[] {Position.C, Position.LW, Position.RW}) {
            for (int i = 0; i < 500; i++) {
                var secondary = SecondaryPositionSampler.sample(primary, rng);
                if (secondary.position() != null) {
                    assertTrue(allowed.contains(secondary.position()),
                        "unexpected secondary position " + secondary.position() + " for primary " + primary);
                    assertFalse(secondary.position() == primary,
                        "secondary position should never equal primary position");
                } else {
                    assertTrue(secondary.familiarity() == 0.0);
                }
            }
        }
    }

    @Test
    void secondaryPositionIsOftenAssignedForCentersAndWingers() {
        RandomGenerator rng = new java.util.SplittableRandom(13L);
        int n = 1000;
        int withSecondary = 0;
        for (int i = 0; i < n; i++) {
            if (SecondaryPositionSampler.sample(Position.C, rng).position() != null) {
                withSecondary++;
            }
        }
        double rate = withSecondary / (double) n;
        assertTrue(rate > 0.3 && rate < 0.42, "center secondary-position rate " + rate + " should be close to 0.36");
    }
}
