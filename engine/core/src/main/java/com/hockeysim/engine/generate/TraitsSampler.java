package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.Archetype;
import com.hockeysim.engine.model.Traits;
import com.hockeysim.engine.params.TraitsParams;
import java.util.Map;
import java.util.random.RandomGenerator;

public final class TraitsSampler {
    private TraitsSampler() {}

    public static Traits sample(
            Archetype dominant, int ovr,
            Integer fightingRating, Integer poiseRating, Integer offensiveAwarenessRating,
            Integer defensivePositioningRating, Integer presetConsistency,
            RandomGenerator rng, TraitsParams params) {

        Map<String, Double> ratingZ = new java.util.LinkedHashMap<>();
        putIfPresent(ratingZ, "fighting", fightingRating, ovr);
        putIfPresent(ratingZ, "poise", poiseRating, ovr);
        putIfPresent(ratingZ, "offensive_awareness", offensiveAwarenessRating, ovr);
        putIfPresent(ratingZ, "defensive_positioning", defensivePositioningRating, ovr);

        // Independent traits first, so trait-trait correlations (applied next) have a base z to blend against.
        Map<String, Double> baseZ = new java.util.LinkedHashMap<>();
        for (String trait : params.distributions().keySet()) {
            baseZ.put(trait, trait.equals("injury_prone") ? rightSkewedZ(rng) : rng.nextGaussian());
        }

        Map<String, Integer> traits = new java.util.LinkedHashMap<>();
        for (String trait : params.distributions().keySet()) {
            double z = baseZ.get(trait);

            // Only the SECOND trait (b) of each pair blends toward the first
            // (a) -- a keeps its independent z. Prevents the double-blend bug
            // where both traits in a pair pulled toward each other.
            for (var corr : params.correlations()) {
                if (corr.b().equals(trait)) {
                    z = corr.rho() * baseZ.get(corr.a()) + Math.sqrt(1 - corr.rho() * corr.rho()) * z;
                }
            }
            for (var corr : params.ratingCorrelations()) {
                if (corr.trait().equals(trait) && ratingZ.containsKey(corr.rating())) {
                    double rz = ratingZ.get(corr.rating());
                    z = corr.rho() * rz + Math.sqrt(1 - corr.rho() * corr.rho()) * z;
                }
            }

            var dist = params.distribution(trait);
            double value = dist.mean() + z * dist.sd();
            for (var tilt : params.archetypeTilts()) {
                if (tilt.trait().equals(trait) && tilt.archetypeLabel().equals(dominant.label())) {
                    value += tilt.delta();
                }
            }
            traits.put(trait, (int) Math.round(value));
        }

        if (presetConsistency != null) {
            traits.put("consistency", presetConsistency);
        }

        return new Traits(
            traits.get("clutch"), traits.get("consistency"), traits.get("injury_prone"), traits.get("leadership"),
            traits.get("work_ethic"), traits.get("temperament"), traits.get("adaptability"), traits.get("loyalty"),
            traits.get("greed"), traits.get("spotlight_comfort"));
    }

    private static void putIfPresent(Map<String, Double> ratingZ, String key, Integer rating, int ovr) {
        if (rating != null) {
            ratingZ.put(key, (rating - ovr) / 15.0);
        }
    }

    private static double rightSkewedZ(RandomGenerator rng) {
        // Gamma-ish right skew via summing 3 uniforms minus their mean, cheap
        // and good enough for an authored (not fitted) distribution.
        double sum = rng.nextDouble() + rng.nextDouble() + rng.nextDouble();
        return (sum - 1.5) * 1.6;
    }
}
