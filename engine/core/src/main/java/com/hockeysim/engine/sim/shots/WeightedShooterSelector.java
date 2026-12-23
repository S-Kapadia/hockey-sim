package com.hockeysim.engine.sim.shots;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import java.util.Map;
import java.util.function.Consumer;
import java.util.Comparator;
import java.util.List;
import java.util.random.RandomGenerator;

public final class WeightedShooterSelector implements ShooterSelector {
    private final BaseRatesParams rates;
    private final double defaultDefenderShare;
    private final double highEndScale;
    private final Consumer<String> warning;

    public WeightedShooterSelector(BaseRatesParams rates, double defaultDefenderShare, Consumer<String> warning) {
        this(rates, defaultDefenderShare, 1.0, warning);
    }

    public WeightedShooterSelector(BaseRatesParams rates, double defaultDefenderShare, double highEndScale,
            Consumer<String> warning) {
        this.rates = rates;
        this.defaultDefenderShare = defaultDefenderShare;
        this.highEndScale = highEndScale;
        this.warning = warning;
    }

    @Override
    public long select(List<ShotCandidate> candidates, double reference, double g, RandomGenerator random) {
        if (candidates.isEmpty() || !Double.isFinite(reference) || !Double.isFinite(g) || g < 0) {
            throw new IllegalArgumentException("invalid shooter selection input");
        }
        var defensemen = candidates.stream().filter(ShotCandidate::defenseman).sorted(Comparator.comparingLong(ShotCandidate::playerId)).toList();
        var forwards = candidates.stream().filter(candidate -> !candidate.defenseman())
            .sorted(Comparator.comparingLong(ShotCandidate::playerId)).toList();
        double dShare = FittedRateResolver.resolve("d_share_of_attempts", "all", rates.defenderAttemptShare(),
            Map.of(), 100, defaultDefenderShare, warning);
        boolean selectDefense = !defensemen.isEmpty() && (forwards.isEmpty() || random.nextDouble() < dShare);
        List<ShotCandidate> group = selectDefense ? defensemen : forwards;
        if (group.isEmpty()) group = defensemen;
        double[] weights = new double[group.size()];
        double total = 0;
        for (int i = 0; i < group.size(); i++) {
            ShotCandidate candidate = group.get(i);
            double highEnd = Math.max(0, (candidate.shotGeneration() - reference - 10) / 10.0);
            double ratingEffect = candidate.defenseman() ? g * 0.35 : g;
            double highRatingScale = candidate.shotGeneration() > reference ? highEndScale : 1.0;
            weights[i] = candidate.toiShare() * candidate.shootTendency()
                * Math.exp(ratingEffect * highRatingScale * (candidate.shotGeneration() - reference) / 10.0
                    + ratingEffect * highEndScale * highEnd * highEnd);
            total += weights[i];
        }
        if (!(total > 0) || !Double.isFinite(total)) throw new IllegalArgumentException("shooter weights must sum positive");
        double roll = random.nextDouble() * total;
        for (int i = 0; i < weights.length; i++) {
            roll -= weights[i];
            if (roll < 0) return group.get(i).playerId();
        }
        return group.get(group.size() - 1).playerId();
    }
}
