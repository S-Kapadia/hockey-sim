package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import com.hockeysim.engine.params.GamePlayParams;
import com.hockeysim.engine.sim.shots.PoissonSampler;
import java.util.Map;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

public final class EmptyNetModel {
    private final BaseRatesParams rates;
    private final GamePlayParams params;
    private final Consumer<String> warning;

    public EmptyNetModel(BaseRatesParams rates, GamePlayParams params, Consumer<String> warning) {
        this.rates = rates;
        this.params = params;
        this.warning = warning;
    }

    public int sampleAttempts(int seconds, long minimumSample, RandomGenerator random) {
        return sampleAttempts(seconds, minimumSample, 1.0, random);
    }

    public int sampleAttempts(int seconds, long minimumSample, double paceMultiplier, RandomGenerator random) {
        double rate = FittedRateResolver.resolve("six_v_five_attempts_per_60", "all",
            rates.emptyNetAttemptsPer60(), Map.of(), minimumSample, params.defaultEmptyNetAttemptsPer60(), warning);
        return PoissonSampler.sample(rate * seconds / 3600.0 * paceMultiplier, random);
    }

    public double goalProbability(long minimumSample) {
        double perAttempt = FittedRateResolver.resolve("en_goal_rate_per_attempt", "all", rates.emptyNetGoalRate(),
            Map.of(), minimumSample, params.defaultEmptyNetGoalRate(), warning);
        return Math.min(1, perAttempt);
    }
}
