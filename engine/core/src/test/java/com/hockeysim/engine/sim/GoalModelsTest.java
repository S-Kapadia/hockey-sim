package com.hockeysim.engine.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.sim.shots.D2cDangerTierModel;
import com.hockeysim.engine.sim.shots.D2cReboundModel;
import com.hockeysim.engine.sim.shots.DangerContext;
import com.hockeysim.engine.sim.shots.DangerTier;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class GoalModelsTest {
    private final Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));

    @Test
    void dangerTierSamplerUsesFiveD2cShares() {
        var model = new D2cDangerTierModel(params.baseRates(), params.gamePlay(), Map.of(), ignored -> {});
        var random = new SplittableRandom(39);
        Map<DangerTier, Integer> counts = new HashMap<>();
        for (int i = 0; i < 10000; i++) {
            counts.merge(model.sample(new DangerContext("5v5/other", 70, 70, 0, 70, 100), random), 1, Integer::sum);
        }
        assertEquals(5, counts.size());
        double total = 0;
        for (DangerTier tier : DangerTier.values()) {
            double observed = counts.get(tier) / 10000.0;
            double expected = params.baseRates().dangerTierShare()
                .get("5v5/other/" + tier.name().toLowerCase(java.util.Locale.ROOT)).central();
            assertEquals(expected, observed, 0.025);
            total += observed;
        }
        assertEquals(1.0, total, 1e-9);
    }

    @Test
    void positionConditionedDangerAndShotTypeFitsAreLoaded() {
        assertTrue(params.baseRates().dangerTierShare().containsKey("5v5/D/other/low"));
        assertTrue(params.baseRates().dangerTierShare().containsKey("5v5/F/other/low"));
        assertTrue(params.baseRates().shotTypeMix().containsKey("D/wrist"));
        assertTrue(params.baseRates().shotTypeMix().containsKey("F/tip"));
        assertTrue(params.baseRates().goalRatePerTier().containsKey("5v5/D/WRIST/medium"));
        String sampled = com.hockeysim.engine.sim.shots.ShotTypeSampler.sample(params.baseRates().shotTypeMix(),
            "D", "Point Shooter", new SplittableRandom(15));
        assertTrue(java.util.Set.of("WRIST", "SNAP", "SLAP", "BACK", "TIP").contains(sampled));
    }

    @Test
    void goalLogOddsIncreaseForShooterAndDecreaseForGoalie() {
        var model = new D2cGoalModel(params.baseRates(), params.gamePlay(), Map.of(), ignored -> {});
        var baseline = new GoalProbabilityContext("5v5/WRIST", DangerTier.MEDIUM, 70, 70, 70, 70, 0, 100);
        double average = model.probability(baseline);
        double eliteShooter = model.probability(new GoalProbabilityContext("5v5/WRIST", DangerTier.MEDIUM,
            80, 70, 70, 70, 0, 100));
        double eliteGoalie = model.probability(new GoalProbabilityContext("5v5/WRIST", DangerTier.MEDIUM,
            70, 80, 70, 70, 0, 100));
        assertTrue(eliteShooter > average);
        assertTrue(eliteGoalie < average);
        double base = params.baseRates().goalRatePerTier().get("5v5/WRIST/medium").central();
        double expected = 1.0 / (1.0 + Math.exp(-(Math.log(base / (1 - base)) + params.gamePlay().goalLogitBias())));
        assertEquals(expected, average, 1e-9);
    }

    @Test
    void homeIceGoalLogitBiasOnlyBenefitsTheHomeShooter() {
        var model = new D2cGoalModel(params.baseRates(), params.gamePlay(), Map.of(), ignored -> {});
        var away = new GoalProbabilityContext("5v5/WRIST", DangerTier.MEDIUM,
            70, 70, 70, 70, 70, 70, 0, false, 100);
        var home = new GoalProbabilityContext("5v5/WRIST", DangerTier.MEDIUM,
            70, 70, 70, 70, 70, 70, 0, true, 100);
        assertTrue(model.probability(home) > model.probability(away));
    }

    @Test
    void goalShooterHighEndCoefficientControlsOnlyTheAboveEightyConvexTerm() {
        var model = new D2cGoalModel(params.baseRates(), params.gamePlay(), Map.of(), ignored -> {});
        var context = new GoalProbabilityContext("5v5/WRIST", DangerTier.MEDIUM,
            90, 70, 70, 80, 70, 70, 0, 100);
        double base = params.baseRates().goalRatePerTier().get("5v5/WRIST/medium").central();
        double logOdds = Math.log(base / (1 - base)) + params.gamePlay().goalLogitBias()
            + params.gamePlay().goalShooterCoefficient()
            + params.gamePlay().goalShooterHighEndCoefficient();
        assertEquals(1.0 / (1.0 + Math.exp(-logOdds)), model.probability(context), 1e-9);
    }

    @Test
    void authoredSaveZonesAreModerateAndWeakGloveIncreasesGoalsOnGloveShots() {
        for (String type : java.util.List.of("WRIST", "SNAP", "SLAP", "BACK", "TIP")) {
            for (DangerTier tier : DangerTier.values()) {
                double[] mix = params.saveZoneMix().forShot(type, tier.name());
                assertEquals(5, mix.length);
                assertEquals(1.0, java.util.Arrays.stream(mix).sum(), 0.001);
                assertTrue(java.util.Arrays.stream(mix).allMatch(value -> value >= 0.10));
            }
        }
        var model = new D2cGoalModel(params.baseRates(), params.gamePlay(), Map.of(), ignored -> {});
        var average = new GoalProbabilityContext("5v5/WRIST", DangerTier.HIGH, 75, 75, 70, 75, 75, 70, 0, 100);
        var weakGlove = new GoalProbabilityContext("5v5/WRIST", DangerTier.HIGH, 75, 60, 70, 75, 75, 70, 0, 100);
        assertTrue(model.probability(weakGlove) > model.probability(average));
    }

    @Test
    void reboundControlLowersFittedReboundProbability() {
        var model = new D2cReboundModel(params.baseRates(), params.gamePlay(), ignored -> {});
        assertEquals(0.08351, model.probability(70, 70, 100), 0.00001);
        assertTrue(model.probability(80, 70, 100) < model.probability(70, 70, 100));
    }

    @Test
    void goalieFormDrawAndEventDriftAreDeterministicAndConsistencyScaled() {
        var model = new GoalieFormModel(params.gamePlay());
        var first = model.initial(80, 70, new SplittableRandom(4));
        var second = model.initial(80, 70, new SplittableRandom(4));
        assertEquals(first, second);
        assertTrue(model.afterEvent(first, true, true, 0) < first);
        assertEquals(first, model.afterEvent(first, true, true, 100), 1e-9);
    }
}
