package com.hockeysim.engine.params;

import java.util.Map;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

public record CompositeWeightsParams(Map<String, Map<String, Double>> weightsByCompositeKey) {

    public Map<String, Double> weights(String compositeKey) {
        Map<String, Double> weights = weightsByCompositeKey.get(compositeKey);
        if (weights == null) {
            throw new ParamsException("composite_weights: no weights for '" + compositeKey + "'");
        }
        return weights;
    }

    public static CompositeWeightsParams fromToml(TomlParseResult toml) {
        Map<String, Map<String, Double>> result = new java.util.LinkedHashMap<>();
        for (String playerType : java.util.List.of("skater", "goalie")) {
            TomlTable table = toml.getTable(playerType);
            if (table == null) {
                throw new ParamsException("composite_weights: missing table '" + playerType + "'");
            }
            for (String compositeName : table.keySet()) {
                TomlTable composite = null;
                try {
                    composite = table.getTable(compositeName);
                } catch (org.tomlj.TomlInvalidTypeException e) {
                    // getTable() throws if entry is not a table
                }
                if (composite == null) {
                    throw new ParamsException(
                        "composite_weights: '" + playerType + "." + compositeName + "' must be a table");
                }
                String key = playerType + "." + compositeName;
                Map<String, Double> weights = new java.util.LinkedHashMap<>();
                double sum = 0.0;
                for (String ratingKey : composite.keySet()) {
                    Double value = composite.getDouble(ratingKey);
                    if (value == null || value <= 0 || value > 1) {
                        throw new ParamsException(
                            "composite_weights: '" + key + "." + ratingKey + "' must be in (0, 1]");
                    }
                    weights.put(ratingKey, value);
                    sum += value;
                }
                if (Math.abs(sum - 1.0) > 1e-6) {
                    throw new ParamsException(
                        "composite_weights: '" + key + "' weights sum to " + sum + ", must sum to 1.0");
                }
                result.put(key, unmodifiable(weights));
            }
        }
        return new CompositeWeightsParams(unmodifiable(result));
    }

    // Map.copyOf randomizes iteration order per-JVM-process (ImmutableCollections
    // SALT32L). Ovr.weighted/SkaterComposites.weighted/GoalieComposites.weighted
    // sum this map's entries via entrySet() -- floating-point addition is not
    // associative, so a randomized summation order can round a composite (and
    // therefore the target-OVR convergence loop built on it) to a different int
    // in a different process, breaking --seed reproducibility even though no
    // RNG draw is involved here. Collections.unmodifiableMap over a
    // LinkedHashMap preserves TOML key order so the sum order is stable.
    private static <K, V> Map<K, V> unmodifiable(Map<K, V> source) {
        return java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(source));
    }
}
