package com.hockeysim.engine.sim.penalties;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import com.hockeysim.engine.params.GamePlayParams;
import java.util.Map;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

public final class D2cPenaltyModel implements com.hockeysim.engine.sim.PenaltyModel {
    private final BaseRatesParams rates;
    private final GamePlayParams params;
    private final Map<String, String> parentKeys;
    private final Consumer<String> warning;

    public D2cPenaltyModel(BaseRatesParams rates, GamePlayParams params,
            Map<String, String> parentKeys, Consumer<String> warning) {
        this.rates = rates;
        this.params = params;
        this.parentKeys = Map.copyOf(parentKeys);
        this.warning = warning;
    }

    @Override
    public PenaltyOutcome sample(PenaltyContext context, RandomGenerator random) {
        if (random.nextDouble() >= chance(context)) return PenaltyOutcome.NONE;
        double typeRoll = random.nextDouble();
        double[] typeWeights = new double[params.defaultPenaltyTypeMix().size()];
        var types = params.defaultPenaltyTypeMix().keySet().stream().sorted().toList();
        double totalWeight = 0;
        for (int i = 0; i < types.size(); i++) {
            String type = types.get(i);
            double share = FittedRateResolver.resolve("penalty_type_mix", type, rates.penaltyTypeMix(),
                Map.of(), context.minimumSample(), params.defaultPenaltyTypeMix().get(type), warning);
            typeWeights[i] = share;
            totalWeight += share;
        }
        double cumulative = 0;
        for (int i = 0; i < types.size(); i++) {
            cumulative += typeWeights[i] / totalWeight;
            if (typeRoll < cumulative) return outcome(types.get(i));
        }
        return random.nextDouble() < params.penaltyCoincidentalShare()
            ? PenaltyOutcome.COINCIDENTAL_MINORS : PenaltyOutcome.MINOR;
    }

    public double chance(PenaltyContext context) {
        double base = FittedRateResolver.resolve("penalties_per_60", context.stateKey(), rates.penaltiesPer60(),
            parentKeys, context.minimumSample(), params.defaultPenaltiesPer60(), warning);
        double rate = params.penaltyRateMultiplier() * base
            * Math.exp(params.penaltyDisciplineCoefficient() * (context.discipline() - context.average()) / 10.0)
            * Math.exp(params.penaltyPhysicalCoefficient() * (context.physicalTendency() - context.average()) / 10.0)
            * (1 + params.agitatorOpponentRateMultiplier() * Math.max(0, context.opponentAgitatorBlendWeight()));
        return Math.max(0, Math.min(1, 1 - Math.exp(-rate * context.segmentSeconds() / 3600.0)));
    }

    public boolean fightOccurs(int segmentSeconds, RandomGenerator random) {
        double perGame = FittedRateResolver.resolve("fights_per_game", "all", rates.fightsPerGame(),
            Map.of(), 1, params.defaultFightsPerGame(), warning);
        return random.nextDouble() < 1 - Math.exp(-perGame * segmentSeconds / 3600.0);
    }

    private PenaltyOutcome outcome(String type) {
        return switch (type) {
            case "MAJ" -> PenaltyOutcome.MAJOR;
            case "PS" -> PenaltyOutcome.PENALTY_SHOT;
            case "GAM" -> PenaltyOutcome.FIGHT;
            case "MIN", "MAT", "MIS", "BEN" -> PenaltyOutcome.MINOR;
            default -> PenaltyOutcome.MINOR;
        };
    }
}
