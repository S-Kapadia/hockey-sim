package com.hockeysim.engine.sim.shots;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.sim.AttemptRateContext;
import com.hockeysim.engine.sim.D2cAttemptVolumeModel;
import com.hockeysim.engine.sim.GameRatingProvider;
import com.hockeysim.engine.sim.OnIceAttemptRatings;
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
        double expected = model.expectedAttempts(new AttemptRateContext("5v5/tied", 70, 70, 70, 70, 45, 100));
        assertEquals(58.08 * params.gameplay.attemptVolumeMultiplier() * 45 / 3600, expected, 0.01);
        double elevated = model.expectedAttempts(new AttemptRateContext("5v5/tied", 80, 70, 70, 70, 45, 100));
        assertEquals(Math.exp(params.gameplay.attemptOffenceCoefficient()), elevated / expected, 1e-9);
        double belowAverageDefence = model.expectedAttempts(new AttemptRateContext("5v5/tied", 70, 60, 70, 70, 45, 100));
        double aboveAverageDefence = model.expectedAttempts(new AttemptRateContext("5v5/tied", 70, 80, 70, 70, 45, 100));
        assertEquals(Math.exp(params.gameplay.attemptDefenceCoefficient()), belowAverageDefence / expected, 1e-9);
        assertEquals(Math.exp(-params.gameplay.attemptDefenceCoefficient()), aboveAverageDefence / expected, 1e-9);
    }

    @Test
    void deployedFiveSkaterUnitRatingsDriveTheExpectedAttemptMultipliers() {
        GameRatingProvider ratings = new GameRatingProvider() {
            public double shotGeneration(long id) { return id <= 5 ? 80 : 70; }
            public double transitionRating(long id) { return id <= 5 ? 80 : 70; }
            public double playmakingRating(long id) { return id <= 5 ? 80 : 70; }
            public double defensiveRating(long id) { return id >= 11 ? 60 : 70; }
            public double shotBlockingRating(long id) { return id >= 11 ? 60 : 70; }
            public double shooterRating(long id) { return 70; }
            public double goalieZoneRating(long id, DangerTier tier) { return 70; }
            public double shotGenerationReference() { return 70; }
            public double shooterReference() { return 70; }
            public double goalieReference() { return 70; }
            public double defenceReference() { return 70; }
        };
        var model = new D2cAttemptVolumeModel(params.baseRates, params.gameplay, Map.of(), ignored -> {});
        var averageUnit = List.of(6L, 7L, 8L, 9L, 10L);
        var elevatedOffence = OnIceAttemptRatings.from(List.of(1L, 2L, 3L, 4L, 5L), averageUnit, ratings);
        var weakDefence = OnIceAttemptRatings.from(averageUnit, List.of(11L, 12L, 13L, 14L, 15L), ratings);
        double baseline = model.expectedAttempts(new AttemptRateContext("5v5/tied", 70, 70,
            70, 70, 45, 100));
        double offenceAdvantage = model.expectedAttempts(new AttemptRateContext("5v5/tied", elevatedOffence.offence(),
            elevatedOffence.defence(), 70, 70, 45, 100));
        double defenceAdvantage = model.expectedAttempts(new AttemptRateContext("5v5/tied", weakDefence.offence(),
            weakDefence.defence(), 70, 70, 45, 100));
        assertEquals(80, elevatedOffence.offence(), 1e-9);
        assertEquals(Math.exp(params.gameplay.attemptOffenceCoefficient()), offenceAdvantage / baseline, 1e-9);
        assertEquals(60, weakDefence.defence(), 1e-9);
        assertEquals(Math.exp(params.gameplay.attemptDefenceCoefficient()), defenceAdvantage / baseline, 1e-9);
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
