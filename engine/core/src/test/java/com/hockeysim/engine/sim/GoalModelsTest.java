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
