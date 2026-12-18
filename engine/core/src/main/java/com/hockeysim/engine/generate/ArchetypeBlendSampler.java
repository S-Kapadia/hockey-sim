package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.Archetype;
import com.hockeysim.engine.model.ArchetypeBlend;
import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.params.ArchetypeSharesParams;
import java.util.Map;
import java.util.random.RandomGenerator;

public final class ArchetypeBlendSampler {
    private static final double PURE_THRESHOLD = 0.97;

    private ArchetypeBlendSampler() {}

    // Decision 5: dominant weight ~ Beta(6,2) (mean 0.75), one secondary
    // sampled from the position's archetype_shares.toml table excluding the
    // dominant.
    public static ArchetypeBlend sample(Position position, RandomGenerator rng, ArchetypeSharesParams params) {
        Map<Archetype, Double> shareTable = new java.util.LinkedHashMap<>();
        for (var entry : params.shares(position.name()).entrySet()) {
            shareTable.put(Archetype.fromLabel(entry.getKey()), entry.getValue());
        }
        Archetype dominant = weightedPick(shareTable, rng);

        double dominantWeight = sampleBeta(6, 2, rng);
        if (dominantWeight >= PURE_THRESHOLD) {
            return new ArchetypeBlend(dominant, 1.0, null, 0.0);
        }

        Map<Archetype, Double> withoutDominant = new java.util.LinkedHashMap<>(shareTable);
        withoutDominant.remove(dominant);
        Archetype secondary = weightedPick(withoutDominant, rng);
        return new ArchetypeBlend(dominant, dominantWeight, secondary, 1.0 - dominantWeight);
    }

    private static Archetype weightedPick(Map<Archetype, Double> shares, RandomGenerator rng) {
        double total = shares.values().stream().mapToDouble(Double::doubleValue).sum();
        double roll = rng.nextDouble() * total;
        double cumulative = 0;
        for (var entry : shares.entrySet()) {
            cumulative += entry.getValue();
            if (roll < cumulative) {
                return entry.getKey();
            }
        }
        return shares.keySet().stream().reduce((a, b) -> b).orElseThrow();
    }

    // Beta(a,b) via two Gamma(shape,1) draws (Marsaglia-Tsang), a,b >= 1.
    private static double sampleBeta(double a, double b, RandomGenerator rng) {
        double x = sampleGamma(a, rng);
        double y = sampleGamma(b, rng);
        return x / (x + y);
    }

    private static double sampleGamma(double shape, RandomGenerator rng) {
        double d = shape - 1.0 / 3.0;
        double c = 1.0 / Math.sqrt(9.0 * d);
        while (true) {
            double x, v;
            do {
                x = rng.nextGaussian();
                v = 1.0 + c * x;
            } while (v <= 0);
            v = v * v * v;
            double u = rng.nextDouble();
            if (u < 1.0 - 0.0331 * x * x * x * x) {
                return d * v;
            }
            if (Math.log(u) < 0.5 * x * x + d * (1.0 - v + Math.log(v))) {
                return d * v;
            }
        }
    }
}
