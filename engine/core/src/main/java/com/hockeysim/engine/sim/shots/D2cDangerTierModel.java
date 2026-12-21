package com.hockeysim.engine.sim.shots;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import com.hockeysim.engine.params.GamePlayParams;
import java.util.Map;
import java.util.List;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

public final class D2cDangerTierModel implements DangerTierModel {
    private final BaseRatesParams rates;
    private final GamePlayParams params;
    private final Map<String, String> parentKeys;
    private final Consumer<String> warning;

    public D2cDangerTierModel(BaseRatesParams rates, GamePlayParams params,
            Map<String, String> parentKeys, Consumer<String> warning) {
        this.rates = rates;
        this.params = params;
        this.parentKeys = Map.copyOf(parentKeys);
        this.warning = warning;
    }

    @Override
    public DangerTier sample(DangerContext context, RandomGenerator random) {
        String state = context.stateContextKey();
        String shotContext = null;
        for (String fixed : List.of("other", "rush", "rebound")) {
            if (state.endsWith("/" + fixed)) {
                state = state.substring(0, state.length() - fixed.length() - 1);
                shotContext = fixed;
                break;
            }
        }
        if (shotContext == null && state.endsWith("/all"))
            state = state.substring(0, state.length() - 4);
        if (shotContext == null) shotContext = chooseContext(state, context.minimumSample(), random);
        double[] logits = new double[DangerTier.values().length];
        double max = Double.NEGATIVE_INFINITY;
        for (DangerTier tier : DangerTier.values()) {
            String key = state + "/" + shotContext + "/" + tier.name().toLowerCase(java.util.Locale.ROOT);
            double base = FittedRateResolver.resolve("danger_tier_share", key, rates.dangerTierShare(),
                parentKeys, context.minimumSample(), params.defaultDangerTierShare(), warning);
            int i = tier.ordinal();
            logits[i] = Math.log(Math.max(base, 1e-12))
                + params.dangerTierTilt() * (context.offense() - context.average()) / 10.0
                - params.dangerTierTilt() * (context.defence() - context.average()) / 10.0
                + params.dangerTierTilt() * context.risk();
            max = Math.max(max, logits[i]);
        }
        double total = 0;
        for (int i = 0; i < logits.length; i++) total += logits[i] = Math.exp(logits[i] - max);
        double roll = random.nextDouble() * total;
        for (int i = 0; i < logits.length; i++) {
            roll -= logits[i];
            if (roll < 0) return DangerTier.values()[i];
        }
        return DangerTier.VERY_HIGH;
    }

    private String chooseContext(String state, long minimumSample, RandomGenerator random) {
        String[] contexts = {"other", "rush", "rebound"};
        long[] weights = new long[contexts.length];
        long total = 0;
        for (int i=0; i<contexts.length; i++) {
            String key = state + "/" + contexts[i] + "/very_low";
            BaseRatesParams.RateEntry entry = rates.dangerTierShare().get(key);
            if (entry != null && entry.n() >= minimumSample) weights[i] = entry.n();
            total += weights[i];
        }
        if (total == 0) return "other";
        long roll = (long)(random.nextDouble() * total);
        for (int i=0; i<contexts.length; i++) {
            roll -= weights[i];
            if (roll < 0) return contexts[i];
        }
        return contexts[contexts.length - 1];
    }
}
