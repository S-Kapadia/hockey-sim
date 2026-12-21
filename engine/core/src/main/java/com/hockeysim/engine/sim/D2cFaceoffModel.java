package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import com.hockeysim.engine.params.GamePlayParams;
import java.util.Map;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

public final class D2cFaceoffModel implements FaceoffModel {
    private final BaseRatesParams rates;
    private final GamePlayParams params;
    private final Consumer<String> warning;

    public D2cFaceoffModel(BaseRatesParams rates, GamePlayParams params, Consumer<String> warning) {
        this.rates = rates;
        this.params = params;
        this.warning = warning;
    }

    @Override
    public FaceoffOutcome sample(FaceoffContext context, RandomGenerator random) {
        double off = zone("O", context.minimumSample());
        double neutral = zone("N", context.minimumSample());
        double def = zone("D", context.minimumSample());
        double roll = random.nextDouble();
        FaceoffZone zone = roll < off ? FaceoffZone.OFFENSIVE
            : roll < off + neutral ? FaceoffZone.NEUTRAL : FaceoffZone.DEFENSIVE;
        double p = params.faceoffRatingCoefficient() * (context.homeCenterRating() - context.awayCenterRating());
        double homeWin = 1.0 / (1.0 + Math.exp(-p));
        return new FaceoffOutcome(zone, random.nextDouble() < homeWin);
    }

    public double fittedFaceoffsPerGame(long minimumSample) {
        return FittedRateResolver.resolve("faceoffs_per_game_total", "all", rates.faceoffsPerGame(), Map.of(),
            minimumSample, params.defaultFaceoffsPerGame(), warning);
    }

    private double zone(String key, long minimumSample) {
        double fallback = key.equals("O") ? params.defaultFaceoffOffensiveZoneShare()
            : key.equals("N") ? 0.30261 : Math.max(0, 1 - params.defaultFaceoffOffensiveZoneShare() - 0.30261);
        return FittedRateResolver.resolve("faceoff_zone_mix", key, rates.faceoffZoneMix(), Map.of(),
            minimumSample, fallback, warning);
    }
}
