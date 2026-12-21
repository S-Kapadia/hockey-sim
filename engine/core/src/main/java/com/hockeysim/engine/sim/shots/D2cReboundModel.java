package com.hockeysim.engine.sim.shots;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import com.hockeysim.engine.params.GamePlayParams;
import java.util.Map;
import java.util.function.Consumer;

public final class D2cReboundModel {
    private final BaseRatesParams rates;
    private final GamePlayParams params;
    private final Consumer<String> warning;

    public D2cReboundModel(BaseRatesParams rates, GamePlayParams params, Consumer<String> warning) {
        this.rates = rates;
        this.params = params;
        this.warning = warning;
    }

    public double probability(double goalieReboundControl, double average, long minimumSample) {
        double base = FittedRateResolver.resolve("rebound_rate_after_save", "all", rates.reboundRateAfterSave(),
            Map.of(), minimumSample, params.defaultReboundRateAfterSave(), warning);
        double adjusted = base * Math.exp(-params.reboundControlTilt() * (goalieReboundControl - average) / 10.0);
        return Math.max(0, Math.min(1, adjusted));
    }
}
