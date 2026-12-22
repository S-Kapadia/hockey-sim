package com.hockeysim.engine.sim.shots;

import com.hockeysim.engine.params.BaseRatesParams;
import com.hockeysim.engine.params.FittedRateResolver;
import java.util.Map;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

/** Position-fitted shot-type mix with small archetype-specific authored tilts. */
public final class ShotTypeSampler {
    private static final String[] TYPES = {"wrist", "snap", "slap", "backhand", "tip"};
    private ShotTypeSampler() {}

    public static String sample(Map<String, BaseRatesParams.RateEntry> fitted, String position,
            String archetype, RandomGenerator random) {
        double[] weights = new double[TYPES.length];
        double total = 0;
        for (int i = 0; i < TYPES.length; i++) {
            BaseRatesParams.RateEntry rate = fitted.get(position + "/" + TYPES[i]);
            weights[i] = rate == null ? 0.2 : rate.central();
            String label = archetype == null ? "" : archetype.toLowerCase(java.util.Locale.ROOT);
            double tilt = switch (TYPES[i]) {
                case "wrist" -> label.contains("sniper") || label.contains("playmaker") ? 1.15 : 1.0;
                case "snap" -> label.contains("sniper") ? 1.1 : 1.0;
                case "slap" -> label.contains("point") || label.contains("offensive defense") ? 1.2 : 1.0;
                case "backhand" -> label.contains("grinder") || label.contains("net-front") ? 1.15 : 1.0;
                default -> label.contains("net-front") || label.contains("power forward") ? 1.25 : 1.0;
            };
            weights[i] *= tilt;
            total += weights[i];
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < TYPES.length; i++) {
            roll -= weights[i];
            if (roll < 0) return TYPES[i].equals("backhand") ? "BACK" : TYPES[i].toUpperCase(java.util.Locale.ROOT);
        }
        return "TIP";
    }
}
