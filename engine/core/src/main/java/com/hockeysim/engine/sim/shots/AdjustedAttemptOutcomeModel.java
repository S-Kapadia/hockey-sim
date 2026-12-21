package com.hockeysim.engine.sim.shots;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import com.hockeysim.engine.params.GamePlayParams;
import java.util.Map;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

public final class AdjustedAttemptOutcomeModel implements AttemptOutcomeModel {
    private final BaseRatesParams rates;
    private final GamePlayParams params;
    private final Map<String, String> blockedParents;
    private final Map<String, String> missedParents;
    private final Consumer<String> warning;

    public AdjustedAttemptOutcomeModel(BaseRatesParams rates, GamePlayParams params,
            Map<String, String> blockedParents, Map<String, String> missedParents, Consumer<String> warning) {
        this.rates = rates;
        this.params = params;
        this.blockedParents = Map.copyOf(blockedParents);
        this.missedParents = Map.copyOf(missedParents);
        this.warning = warning;
    }

    @Override
    public AttemptOutcome sample(ShotContext context, RandomGenerator random) {
        double baseBlocked = FittedRateResolver.resolve("blocked_share", context.stateKey(), rates.blockedShare(),
            blockedParents, context.minimumSample(), params.defaultBlockedShare(), warning);
        double baseMissed = FittedRateResolver.resolve("missed_share", context.stateKey(), rates.missedShare(),
            missedParents, context.minimumSample(), params.defaultMissedShare(), warning);
        double blocked = baseBlocked
            * Math.exp(params.blockedTilt() * (context.opposingShotBlocking() - context.average()) / 10.0);
        double missed = baseMissed
            * Math.exp(-params.accuracyTilt() * (context.shooterAccuracy() - context.average()) / 10.0);
        blocked = Math.min(1.0, blocked);
        missed = Math.min(1.0, missed);
        double sum = blocked + missed;
        if (sum > 1.0) {
            blocked /= sum;
            missed /= sum;
        }
        double roll = random.nextDouble();
        if (roll < blocked) return AttemptOutcome.BLOCKED;
        if (roll < blocked + missed) return AttemptOutcome.MISSED;
        return AttemptOutcome.ON_NET;
    }
}
