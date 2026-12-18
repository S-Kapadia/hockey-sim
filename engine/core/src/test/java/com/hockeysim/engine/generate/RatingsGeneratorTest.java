package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.*;
import com.hockeysim.engine.params.*;
import java.nio.file.Path;
import java.util.List;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class RatingsGeneratorTest {

    private final ArchetypeShapesParams shapes = ArchetypeShapesParams.fromToml(
        parseToml("authored/archetype_shapes.toml"));
    private final CompositeWeightsParams compositeWeights = CompositeWeightsParams.fromToml(
        parseToml("authored/composite_weights.toml"));
    private final OvrWeightsParams ovrWeights = OvrWeightsParams.fromToml(
        parseToml("authored/ovr_weights.toml"));

    private static org.tomlj.TomlParseResult parseToml(String relativePath) {
        try {
            return Toml.parse(Path.of(System.getProperty("paramsDir"), relativePath));
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void meanGeneratedOvrIsWithinOneOfTheTargetForEveryForwardArchetype() {
        for (Archetype archetype : archetypesOf(PlayerGroup.FORWARD)) {
            assertMeanOvrNearTarget(Position.C, archetype, 70);
        }
    }

    @Test
    void meanGeneratedOvrIsWithinOneOfTheTargetForEveryDefenseArchetype() {
        for (Archetype archetype : archetypesOf(PlayerGroup.DEFENSE)) {
            assertMeanOvrNearTarget(Position.D, archetype, 70);
        }
    }

    @Test
    void meanGeneratedOvrIsWithinOneOfTheTargetAtAGenerationalLevel() {
        // Decision: the convergence loop must hold even at the extreme end of
        // the scale, where the iteration cap is most likely to bind.
        for (Archetype archetype : archetypesOf(PlayerGroup.FORWARD)) {
            assertMeanOvrNearTarget(Position.C, archetype, 97);
        }
    }

    @Test
    void meanGeneratedOvrIsWithinOneOfTheTargetAtTheSkaterFloor() {
        // 2026-12-17 review, second pass: the floor moved to 25 -- shapes
        // with a large negative delta (e.g. Enforcer's -18s) must still
        // converge without going negative or getting stuck against 0.
        // Covers every SKATER archetype (forward AND defense) at the floor
        // -- 25 is a skater-wide floor, not forward-specific.
        for (Archetype archetype : archetypesOf(PlayerGroup.FORWARD)) {
            assertMeanOvrNearTarget(Position.C, archetype, 25);
        }
        for (Archetype archetype : archetypesOf(PlayerGroup.DEFENSE)) {
            assertMeanOvrNearTarget(Position.D, archetype, 25);
        }
    }

    @Test
    void meanGeneratedOvrIsWithinOneOfTheTargetForEveryGoalieArchetype() {
        for (Archetype archetype : archetypesOf(PlayerGroup.GOALIE)) {
            assertGoalieMeanOvrNearTarget(archetype, 70);
        }
    }

    @Test
    void meanGeneratedOvrIsWithinOneOfTheTargetAtTheGoalieFloor() {
        for (Archetype archetype : archetypesOf(PlayerGroup.GOALIE)) {
            assertGoalieMeanOvrNearTarget(archetype, 30);
        }
    }

    @Test
    void generatedOvrNeverLandsBelowTheFloorEvenWithATargetAtOrNearIt() {
        RandomGenerator rng = new java.util.SplittableRandom(131L);
        ArchetypeBlend enforcer = new ArchetypeBlend(Archetype.ENFORCER, 1.0, null, 0.0); // worst-case: large negative shape deltas
        for (int i = 0; i < 300; i++) {
            SkaterRatings r = RatingsGenerator.skaterRatings(
                Position.C, enforcer, 25, 0.0, rng, shapes, compositeWeights, ovrWeights);
            int ovr = Ovr.forSkater(Position.C, SkaterComposites.from(r, compositeWeights), ovrWeights);
            assertTrue(ovr >= 25, "skater OVR " + ovr + " fell below the floor of 25");
        }
        for (int i = 0; i < 300; i++) {
            GoalieRatings g = RatingsGenerator.goalieRatings(
                new ArchetypeBlend(Archetype.ATHLETIC, 1.0, null, 0.0), 30, 190, 50, rng, shapes, compositeWeights, ovrWeights);
            int ovr = Ovr.forGoalie(GoalieComposites.from(g, 190, 50, compositeWeights), ovrWeights);
            assertTrue(ovr >= 30, "goalie OVR " + ovr + " fell below the floor of 30");
        }
    }

    @Test
    void wingersGetAFixedFaceoffOffsetInsteadOfTheArchetypeShape() {
        // Revised 2026-12-17: wingers no longer just get the shape zeroed --
        // they get a flat -10 offset (RatingsGenerator.WINGER_FACEOFF_OFFSET)
        // so a winger is systematically worse at faceoffs than a center of
        // the same archetype/target, not merely "unshaped".
        RandomGenerator rng = new java.util.SplittableRandom(1L);
        ArchetypeBlend pureMatchup = new ArchetypeBlend(Archetype.MATCHUP_FORWARD, 1.0, null, 0.0);

        int n = 300;
        int centerSum = 0;
        int wingerSum = 0;
        for (int i = 0; i < n; i++) {
            centerSum += RatingsGenerator.skaterRatings(
                Position.C, pureMatchup, 70, 0.0, rng, shapes, compositeWeights, ovrWeights).faceoffs();
            wingerSum += RatingsGenerator.skaterRatings(
                Position.LW, pureMatchup, 70, 0.0, rng, shapes, compositeWeights, ovrWeights).faceoffs();
        }
        double meanCenterFaceoffs = centerSum / (double) n;
        double meanWingerFaceoffs = wingerSum / (double) n;

        assertTrue(meanWingerFaceoffs < meanCenterFaceoffs,
            "winger mean " + meanWingerFaceoffs + " should be below center mean " + meanCenterFaceoffs);
    }

    private void assertMeanOvrNearTarget(Position position, Archetype archetype, int targetOvr) {
        RandomGenerator rng = new java.util.SplittableRandom(7L);
        ArchetypeBlend blend = new ArchetypeBlend(archetype, 1.0, null, 0.0);

        int n = 300;
        long sum = 0;
        for (int i = 0; i < n; i++) {
            SkaterRatings ratings = RatingsGenerator.skaterRatings(
                position, blend, targetOvr, 0.0, rng, shapes, compositeWeights, ovrWeights);
            SkaterComposites composites = SkaterComposites.from(ratings, compositeWeights);
            sum += Ovr.forSkater(position, composites, ovrWeights);
        }
        double mean = sum / (double) n;

        assertTrue(Math.abs(mean - targetOvr) <= 1.0,
            archetype + " at target " + targetOvr + " had mean OVR " + mean);
    }

    private void assertGoalieMeanOvrNearTarget(Archetype archetype, int targetOvr) {
        RandomGenerator rng = new java.util.SplittableRandom(13L);
        ArchetypeBlend blend = new ArchetypeBlend(archetype, 1.0, null, 0.0);

        int n = 300;
        long sum = 0;
        for (int i = 0; i < n; i++) {
            GoalieRatings ratings = RatingsGenerator.goalieRatings(
                blend, targetOvr, 190, 50, rng, shapes, compositeWeights, ovrWeights);
            GoalieComposites composites = GoalieComposites.from(ratings, 190, 50, compositeWeights);
            sum += Ovr.forGoalie(composites, ovrWeights);
        }
        double mean = sum / (double) n;

        assertTrue(Math.abs(mean - targetOvr) <= 1.0,
            archetype + " at target " + targetOvr + " had mean goalie OVR " + mean);
    }

    private List<Archetype> archetypesOf(PlayerGroup group) {
        return java.util.Arrays.stream(Archetype.values()).filter(a -> a.group() == group).toList();
    }
}
