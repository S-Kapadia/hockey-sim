package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import com.hockeysim.engine.params.GamePlayParams;
import java.util.Map;
import java.util.function.Consumer;

public final class D2cAttemptVolumeModel implements AttemptVolumeModel {
    private final BaseRatesParams rates;
    private final GamePlayParams params;
    private final Map<String, String> parentByState;
    private final Consumer<String> warning;

    public D2cAttemptVolumeModel(BaseRatesParams rates, GamePlayParams params,
            Map<String, String> parentByState, Consumer<String> warning) {
        this.rates = rates;
        this.params = params;
        this.parentByState = Map.copyOf(parentByState);
        this.warning = warning;
    }

    @Override
    public double expectedAttempts(AttemptRateContext context) {
        double base = FittedRateResolver.resolve("shot_attempts_per_60", context.stateKey(),
            rates.shotAttemptsPer60(), parentByState, context.minimumSample(),
            params.defaultShotAttemptsPer60(), warning);
        double attackEffect = Math.exp(params.attemptOffenceCoefficient()
            * (context.attack() - context.averageAttack()) / 10.0);
        double defenceEffect = Math.exp(-params.attemptDefenceCoefficient()
            * (context.defence() - context.averageDefence()) / 10.0);
        return params.attemptVolumeMultiplier() * base * context.segmentSeconds() / 3600.0 * attackEffect * defenceEffect;
    }
}
