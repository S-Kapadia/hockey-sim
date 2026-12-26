package com.hockeysim.engine.sim.shots;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import com.hockeysim.engine.params.GamePlayParams;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

public final class D2cScoringAttributionModel {
    private final BaseRatesParams rates;
    private final GamePlayParams params;
    private final Consumer<String> warning;

    public D2cScoringAttributionModel(BaseRatesParams rates, GamePlayParams params, Consumer<String> warning) {
        this.rates = rates;
        this.params = params;
        this.warning = warning;
    }

    public GoalAssists choose(List<AssistCandidate> eligible, long scorerId, long minimumSample,
            RandomGenerator random) {
        return choose(eligible, scorerId, minimumSample, false, random);
    }

    public GoalAssists choose(List<AssistCandidate> eligible, long scorerId, long minimumSample,
            boolean powerPlay, RandomGenerator random) {
        double assistedShare = FittedRateResolver.resolve("assisted_goal_share", "all", rates.assistedGoalShare(),
            Map.of(), minimumSample, params.defaultAssistedGoalShare(), warning);
        if (eligible.isEmpty() || random.nextDouble() >= assistedShare) {
            return new GoalAssists(OptionalLong.empty(), OptionalLong.empty());
        }
        double assistsPerGoal = FittedRateResolver.resolve("assists_per_goal", "all", rates.assistsPerGoal(),
            Map.of(), minimumSample, assistedShare, warning);
        double oneOrTwo = Math.max(0, Math.min(1, (assistsPerGoal - assistedShare) / assistedShare));
        AssistCandidate primary = chooseWeighted(eligible, scorerId, true, rates.defenderPrimaryAssistShare(),
            params.defaultDPrimaryAssistShare(), minimumSample, random);
        if (primary == null) return new GoalAssists(OptionalLong.empty(), OptionalLong.empty());
        OptionalLong secondary = OptionalLong.empty();
        if (eligible.size() > 1 && random.nextDouble() < oneOrTwo) {
            AssistCandidate candidate = chooseWeighted(eligible.stream().filter(p -> p.playerId() != primary.playerId())
                .toList(), scorerId, false, rates.defenderSecondaryAssistShare(),
                params.defaultDSecondaryAssistShare(), minimumSample, powerPlay, random);
            if (candidate != null) secondary = OptionalLong.of(candidate.playerId());
        }
        return new GoalAssists(OptionalLong.of(primary.playerId()), secondary);
    }

    private AssistCandidate chooseWeighted(List<AssistCandidate> players, long scorerId, boolean primary,
            Map<String, BaseRatesParams.RateEntry> dShares, double defaultDShare, long minimumSample,
            RandomGenerator random) {
        return chooseWeighted(players, scorerId, primary, dShares, defaultDShare, minimumSample, false, random);
    }

    private AssistCandidate chooseWeighted(List<AssistCandidate> players, long scorerId, boolean primary,
            Map<String, BaseRatesParams.RateEntry> dShares, double defaultDShare, long minimumSample,
            boolean powerPlay, RandomGenerator random) {
        List<AssistCandidate> sorted = players.stream().filter(p -> p.playerId() != scorerId)
            .sorted(Comparator.comparingLong(AssistCandidate::playerId)).toList();
        if (sorted.isEmpty()) return null;
        String metric = primary ? "d_share_of_primary_assists" : "d_share_of_secondary_assists";
        double dShare = FittedRateResolver.resolve(metric, "all", dShares, Map.of(), minimumSample,
            defaultDShare, warning);
        dShare = adjustDShare(dShare, params.dAssistShareFactor());
        if (!primary && powerPlay && dShare > 0) {
            double odds = dShare / (1 - dShare) * params.powerPlayDSecondaryAssistOddsMultiplier();
            dShare = odds / (1 + odds);
        }
        boolean chooseD = sorted.stream().anyMatch(AssistCandidate::defenseman)
            && (!sorted.stream().anyMatch(p -> !p.defenseman()) || random.nextDouble() < dShare);
        List<AssistCandidate> group = sorted.stream().filter(p -> p.defenseman() == chooseD).toList();
        if (group.isEmpty()) group = sorted;
        List<Double> weights = new ArrayList<>();
        double total = 0;
        for (AssistCandidate p : group) {
            double strength = params.assistPlaymakingWeight() * (primary ? 1.0 : 0.65)
                * (p.defenseman() ? 1.5 : 1.0);
            double highEnd = Math.max(0, (p.playmaking() - 80) / 10.0);
            double highEndScale = p.defenseman() ? 2.0 : 1.0;
            double weight = p.toiShare() * Math.exp(strength * ((p.playmaking() - 70) / 10.0 + highEnd * highEnd))
                * Math.exp(strength * (highEndScale - 1.0) * highEnd * highEnd)
                * Math.max(0.01, 1 + p.pairChemistry());
            weights.add(weight);
            total += weight;
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < group.size(); i++) {
            roll -= weights.get(i);
            if (roll < 0) return group.get(i);
        }
        return group.get(group.size() - 1);
    }

    static double adjustDShare(double fittedShare, double factor) {
        if (fittedShare <= 0 || fittedShare >= 1 || factor == 1) return fittedShare;
        double odds = fittedShare / (1 - fittedShare) * factor;
        return odds / (1 + odds);
    }
}
