package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.*;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import java.nio.file.Path;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class PlayerGeneratorTest {

    private final Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));

    @Test
    void generatedSkaterLandsOnItsTargetOvr() {
        RandomGenerator rng = new java.util.SplittableRandom(67L);
        var player = PlayerGenerator.generateSkater(Position.C, 24, 72, 2026, null, null, null, null, rng, params);
        assertEquals(72, player.ovr());
    }

    @Test
    void generatedSkaterUsesTheGivenAgeExactly() {
        RandomGenerator rng = new java.util.SplittableRandom(68L);
        var player = PlayerGenerator.generateSkater(Position.D, 31, 65, 2026, null, null, null, null, rng, params);
        assertEquals(2026 - 31, player.identity().birthDate().getYear());
    }

    @Test
    void generatedSkaterGetsASecondaryPositionSometimes() {
        RandomGenerator rng = new java.util.SplittableRandom(69L);
        boolean sawSecondary = false;
        for (int i = 0; i < 100; i++) {
            var player = PlayerGenerator.generateSkater(Position.C, 24, 65, 2026, null, null, null, null, rng, params);
            if (player.identity().secondaryPosition() != null) {
                sawSecondary = true;
            }
        }
        assertTrue(sawSecondary);
    }

    @Test
    void generatedGoalieHasGoalieRatingsAndNoSkaterTendencies() {
        RandomGenerator rng = new java.util.SplittableRandom(71L);
        var player = PlayerGenerator.generateGoalie(24, 68, 2026, null, null, null, null, rng, params);
        assertTrue(player.ratings() instanceof GoalieRatings);
        assertEquals(null, player.skaterTendencies());
    }

    @Test
    void goalieStoredOvrMatchesTheConsistencyValueActuallyUsedDuringGeneration() {
        // Decision 8: generation and storage must use the SAME consistency
        // value -- recomputing OVR from the stored ratings + stored
        // consistency trait must reproduce the stored OVR exactly.
        RandomGenerator rng = new java.util.SplittableRandom(73L);
        var player = PlayerGenerator.generateGoalie(27, 75, 2026, null, null, null, null, rng, params);
        GoalieRatings ratings = (GoalieRatings) player.ratings();
        int recomputedOvr = Ovr.forGoalie(
            GoalieComposites.from(ratings, player.identity().heightCm(), player.traits().consistency(),
                params.compositeWeights()),
            params.ovrWeights());
        assertEquals(player.ovr(), recomputedOvr);
    }

    @Test
    void forcedDraftInfoIsUsedDirectly() {
        RandomGenerator rng = new java.util.SplittableRandom(79L);
        var forced = new DraftInfoGenerator.DraftInfo(false, 2024, 1, 5);
        var player = PlayerGenerator.generateSkater(Position.C, 20, 60, 2026, null, forced, null, null, rng, params);
        assertEquals(forced, player.draftInfo());
    }

    @Test
    void forcedProjectedPotentialIsStoredExactly() {
        RandomGenerator rng = new java.util.SplittableRandom(83L);
        var player = PlayerGenerator.generateSkater(Position.C, 19, 35, 2026, null, null, 70, 6.0, rng, params);
        assertEquals(70, player.ceilings().projectedPotentialOvr());
        assertNotNull(player.ceilings());
    }
}
