package com.hockeysim.engine.sim.shots;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.sim.AttemptRateContext;
import com.hockeysim.engine.sim.D2cAttemptVolumeModel;
import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.GamePlayParams;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class ShotModelsTest {
    private final Loaded params = load();

    @Test
    void attemptVolumeAppliesStateBaseRateAndCenteredAttackDefenseEffects() {
        var model = new D2cAttemptVolumeModel(params.baseRates, params.gameplay, Map.of(), ignored -> {});
        double expected = model.expectedAttempts(new AttemptRateContext("5v5/tied", 70, 70, 70, 45, 100));
        assertEquals(58.08 * params.gameplay.attemptVolumeMultiplier() * 45 / 3600, expected, 0.01);
        double elevated = model.expectedAttempts(new AttemptRateContext("5v5/tied", 80, 70, 70, 45, 100));
        assertTrue(elevated > expected);
    }

    @Test
    void poissonSamplerHasExpectedMeanAndZeroMeanIsAlwaysZero() {
        RandomGenerator random = RandomGeneratorFactoryHolder.create(184);
        double sum = 0;
        int n = 30000;
        for (int i = 0; i < n; i++) sum += PoissonSampler.sample(2.5, random);
        assertEquals(2.5, sum / n, 0.04);
        assertEquals(0, PoissonSampler.sample(0, random));
    }

    @Test
    void weightedShooterSelectionRespectsFittedDefenseShare() {
        List<ShotCandidate> players = List.of(new ShotCandidate(1, 1, 1, 70, false),
            new ShotCandidate(2, 1, 1, 70, true));
        var selector = new WeightedShooterSelector(params.baseRates, params.gameplay.defaultDefenderAttemptShare(),
            ignored -> {});
        RandomGenerator random = RandomGeneratorFactoryHolder.create(98);
        int defenseShots = 0;
        for (int i = 0; i < 20000; i++) if (selector.select(players, 70, 0.10, random) == 2) defenseShots++;
        assertEquals(0.337, defenseShots / 20000.0, 0.012);
    }

    @Test
    void highEndScaleSoftensSelectionWithoutChangingOrdinaryRatingEffect() {
        List<ShotCandidate> players = List.of(new ShotCandidate(1, 1, 1, 70, false),
            new ShotCandidate(2, 1, 1, 100, false));
        var full = new WeightedShooterSelector(params.baseRates, params.gameplay.defaultDefenderAttemptShare(), 1.0,
            ignored -> {});
        var softened = new WeightedShooterSelector(params.baseRates, params.gameplay.defaultDefenderAttemptShare(), 0.5,
            ignored -> {});
        var fullRandom = new java.util.SplittableRandom(418);
        var softenedRandom = new java.util.SplittableRandom(418);
        int fullHigh = 0, softenedHigh = 0;
        for (int i = 0; i < 20000; i++) {
            if (full.select(players, 70, 0.55, fullRandom) == 2) fullHigh++;
            if (softened.select(players, 70, 0.55, softenedRandom) == 2) softenedHigh++;
        }
        assertTrue(softenedHigh < fullHigh - 300);
        assertTrue(softenedHigh > 10000);
    }

    @Test
    void attemptOutcomeProbabilitiesAreAdjustedAndRemainExclusive() {
        var model = new AdjustedAttemptOutcomeModel(params.baseRates, params.gameplay, Map.of(), Map.of(), ignored -> {});
        RandomGenerator random = RandomGeneratorFactoryHolder.create(119);
        int blocked = 0;
        int missed = 0;
        int onNet = 0;
        ShotContext context = new ShotContext("5v5", 70, 70, 70, 100);
        for (int i = 0; i < 20000; i++) {
            switch (model.sample(context, random)) {
                case BLOCKED -> blocked++;
                case MISSED -> missed++;
                case ON_NET -> onNet++;
            }
        }
        assertEquals(20000, blocked + missed + onNet);
        assertEquals(0.266, blocked / 20000.0, 0.015);
        assertEquals(0.223, missed / 20000.0, 0.015);
    }

    private static Loaded load() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        return new Loaded(params.baseRates(), params.gamePlay());
    }

    private record Loaded(BaseRatesParams baseRates, GamePlayParams gameplay) {}

    private static final class RandomGeneratorFactoryHolder {
        private static RandomGenerator create(long seed) {
            return new java.util.SplittableRandom(seed);
        }
    }
}
