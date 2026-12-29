package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import com.hockeysim.engine.params.GamePlayParams;
import com.hockeysim.engine.sim.shots.DangerTier;
import java.util.Map;
import java.util.function.Consumer;

public final class D2cGoalModel implements GoalModel {
    private final BaseRatesParams rates;
    private final GamePlayParams params;
    private final Map<String, String> parentKeys;
    private final Consumer<String> warning;

    public D2cGoalModel(BaseRatesParams rates, GamePlayParams params,
            Map<String, String> parentKeys, Consumer<String> warning) {
        this.rates = rates;
        this.params = params;
        this.parentKeys = Map.copyOf(parentKeys);
        this.warning = warning;
    }

    @Override
    public double probability(GoalProbabilityContext context) {
        String key = context.stateAndTypeKey() + "/" + context.dangerTier().name().toLowerCase(java.util.Locale.ROOT);
        double base = FittedRateResolver.resolve("goal_rate_per_tier", key, rates.goalRatePerTier(),
            parentKeys, context.minimumSample(), params.defaultGoalRatesByDangerTier().get(context.dangerTier().ordinal()),
            warning);
        double safeBase = Math.max(1e-9, Math.min(1 - 1e-9, base));
        double shooterHighEnd = Math.max(0, (context.shooterRating() - 80) / 10.0);
        boolean defenseman = context.stateAndTypeKey().startsWith("5v5/D/")
            || context.stateAndTypeKey().contains("/D/");
        double shooterEffectScale = defenseman ? 0.5 : 1.0;
        double logOdds = Math.log(safeBase / (1 - safeBase))
            + shooterEffectScale * params.goalShooterCoefficient()
                * (context.shooterRating() - context.averageShooter()) / 10.0
            + shooterEffectScale * params.goalShooterHighEndCoefficient() * shooterHighEnd * shooterHighEnd
            - params.goalieCoefficient() * (context.goalieZoneRating() - context.averageGoalie()) / 10.0
            - params.goalDefenceCoefficient() * (context.defence() - context.averageDefence()) / 10.0
            + params.goalLogitBias()
            + (context.stateAndTypeKey().startsWith("5v4/") ? params.powerPlayGoalLogitBias() : 0)
            + (context.homeShooter() ? params.homeIceGoalLogitBias() : 0)
            + context.goalieForm();
        return 1.0 / (1.0 + Math.exp(-logOdds));
    }
}
