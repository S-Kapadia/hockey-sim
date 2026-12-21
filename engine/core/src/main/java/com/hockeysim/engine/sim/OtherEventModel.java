package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import com.hockeysim.engine.params.GamePlayParams;
import com.hockeysim.engine.sim.shots.PoissonSampler;
import java.util.Map;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

public final class OtherEventModel {
    private final BaseRatesParams rates;
    private final GamePlayParams params;
    private final Consumer<String> warning;
    private final Map<String, String> parentKeys;

    public OtherEventModel(BaseRatesParams rates, GamePlayParams params, Map<String, String> parentKeys,
            Consumer<String> warning) {
        this.rates = rates;
        this.params = params;
        this.parentKeys = Map.copyOf(parentKeys);
        this.warning = warning;
    }

    public double expectedCount(String event, int segmentSeconds, long minimumSample) {
        double fallback = switch (event) {
            case "takeaway" -> params.defaultTakeawayPer60();
            case "hit" -> params.defaultHitPer60();
            case "giveaway" -> params.defaultGiveawayPer60();
            case "blocked-shot" -> params.defaultBlockedShotPer60();
            default -> throw new com.hockeysim.engine.params.ParamsException("missing authored event fallback " + event);
        };
        double rate = FittedRateResolver.resolve("other_events_per_60", event + "/all", rates.otherEventsPer60(),
            parentKeys, minimumSample, fallback, warning);
        return rate * segmentSeconds / 3600.0;
    }

    public int sampleCount(String event, int segmentSeconds, long minimumSample, RandomGenerator random) {
        return PoissonSampler.sample(expectedCount(event, segmentSeconds, minimumSample), random);
    }
}
