package com.hockeysim.engine.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.sim.penalties.D2cPenaltyModel;
import com.hockeysim.engine.sim.penalties.PenaltyContext;
import com.hockeysim.engine.sim.penalties.PenaltyOutcome;
import com.hockeysim.engine.sim.shots.AssistCandidate;
import com.hockeysim.engine.sim.shots.D2cScoringAttributionModel;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class EventModelsTest {
    private final Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));

    @Test
    void faceoffUsesLogisticRatingDifferenceAndFittedZoneMix() {
        var model = new D2cFaceoffModel(params.baseRates(), params.gamePlay(), ignored -> {});
        var random = new SplittableRandom(6);
        int wins = 0;
        int offensive = 0;
        for (int i = 0; i < 10000; i++) {
            var result = model.sample(new FaceoffContext(70, 70, 100), random);
            if (result.homeWon()) wins++;
            if (result.zone() == FaceoffZone.OFFENSIVE) offensive++;
        }
        assertEquals(0.5, wins / 10000.0, 0.02);
        assertEquals(params.baseRates().faceoffZoneMix().get("O").central(), offensive / 10000.0, 0.02);
        assertEquals(56.54289, model.fittedFaceoffsPerGame(100), 0.001);
    }

    @Test
    void penaltyRateUsesDisciplinePhysicalAndAgitatorMultipliers() {
        var model = new D2cPenaltyModel(params.baseRates(), params.gamePlay(), Map.of(), ignored -> {});
        var average = new PenaltyContext("5v5/all", 45, 70, 70, 70, 0, 100);
        var lowDiscipline = new PenaltyContext("5v5/all", 45, 60, 70, 70, 0, 100);
        var agitator = new PenaltyContext("5v5/all", 45, 70, 70, 70, 1, 100);
        assertTrue(model.chance(lowDiscipline) > model.chance(average));
        assertTrue(model.chance(agitator) > model.chance(average));
        assertEquals(PenaltyOutcome.NONE, model.sample(average, new FixedRandom(0.999)));
    }

    @Test
    void assistsChooseDistinctEligiblePlayersAndExcludeScorer() {
        var model = new D2cScoringAttributionModel(params.baseRates(), params.gamePlay(), ignored -> {});
        var candidates = List.of(new AssistCandidate(2, 1, 80, 0, false),
            new AssistCandidate(3, 1, 75, 0, true), new AssistCandidate(4, 1, 70, 0, false));
        var assists = model.choose(candidates, 2, 100, new SplittableRandom(8));
        assertTrue(assists.primary().isPresent());
        assertFalse(assists.primary().getAsLong() == 2);
        assertTrue(assists.secondary().isEmpty() || assists.secondary().getAsLong() != assists.primary().getAsLong());
    }

    @Test
    void powerPlayBoostOnlyRaisesDefensemanSecondaryAssistShare() {
        var model = new D2cScoringAttributionModel(params.baseRates(), params.gamePlay(), ignored -> {});
        var candidates = List.of(new AssistCandidate(2, 1, 70, 0, false),
            new AssistCandidate(3, 1, 70, 0, true), new AssistCandidate(4, 1, 70, 0, false));
        var evenRandom = new SplittableRandom(81);
        var ppRandom = new SplittableRandom(81);
        int evenDSecondary = 0, ppDSecondary = 0, evenTwoAssist = 0, ppTwoAssist = 0;
        for (int i = 0; i < 20000; i++) {
            var even = model.choose(candidates, 1, 1, false, evenRandom);
            var pp = model.choose(candidates, 1, 1, true, ppRandom);
            if (even.secondary().isPresent()) { evenTwoAssist++; if (even.secondary().getAsLong() == 3) evenDSecondary++; }
            if (pp.secondary().isPresent()) { ppTwoAssist++; if (pp.secondary().getAsLong() == 3) ppDSecondary++; }
        }
        assertEquals(evenTwoAssist, ppTwoAssist);
        assertTrue(ppDSecondary / (double) ppTwoAssist > evenDSecondary / (double) evenTwoAssist + 0.12);
    }

    @Test
    void otherEventRateScalesBySegmentDuration() {
        var model = new OtherEventModel(params.baseRates(), params.gamePlay(), Map.of(), ignored -> {});
        assertEquals(21.73 * 45 / 3600.0, model.expectedCount("hit", 45, 100), 0.001);
    }

    @Test
    void goaliePullInjuryAndPlusMinusFollowTheirRules() {
        assertTrue(new GoaliePullPolicy(params.gamePlay()).shouldPull(1, 40, false));
        assertFalse(new GoaliePullPolicy(params.gamePlay()).shouldPull(3, 40, false));
        assertFalse(new GoaliePullPolicy(params.gamePlay()).shouldPull(1, 40, true));
        assertTrue(new InGameInjuryModel(params.gamePlay()).injured(45, 1, 1, 1, new FixedRandom(0)));
        assertTrue(PlusMinusAttribution.counts(com.hockeysim.engine.sim.Strength.SHORT_HANDED));
        assertTrue(PlusMinusAttribution.counts(com.hockeysim.engine.sim.Strength.EMPTY_NET));
        assertFalse(PlusMinusAttribution.counts(com.hockeysim.engine.sim.Strength.POWER_PLAY));
    }

    @Test
    void emptyNetRatesAreTypedAndSampled() {
        var model = new EmptyNetModel(params.baseRates(), params.gamePlay(), ignored -> {});
        assertEquals(0.45103, model.goalProbability(100), 0.001);
        assertTrue(model.sampleAttempts(60, 100, new SplittableRandom(2)) >= 0);
    }

    private static final class FixedRandom implements RandomGenerator {
        private final double value;
        private FixedRandom(double value) { this.value = value; }
        @Override public long nextLong() { return (long) (value * Long.MAX_VALUE); }
        @Override public double nextDouble() { return value; }
    }
}
