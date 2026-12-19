package com.hockeysim.engine.params;

import java.util.Map;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

public record OvrWeightsParams(Map<String, Map<String, Double>> weightsByPositionKey) {

    public Map<String, Double> weights(String positionKey) {
        Map<String, Double> weights = weightsByPositionKey.get(positionKey);
        if (weights == null) {
            throw new ParamsException("ovr_weights: no weights for '" + positionKey + "'");
        }
        return weights;
    }

    public static OvrWeightsParams fromToml(TomlParseResult toml) {
        Map<String, Map<String, Double>> result = new java.util.LinkedHashMap<>();
        for (String playerType : java.util.List.of("skater", "goalie")) {
            TomlTable table = toml.getTable(playerType);
            if (table == null) {
                throw new ParamsException("ovr_weights: missing table '" + playerType + "'");
            }
            for (String positionName : table.keySet()) {
                TomlTable composites = null;
                try {
                    composites = table.getTable(positionName);
                } catch (org.tomlj.TomlInvalidTypeException e) {
                    // getTable() throws if entry is not a table
                }
                if (composites == null) {
                    throw new ParamsException(
                        "ovr_weights: '" + playerType + "." + positionName + "' must be a table");
                }
                String key = playerType + "." + positionName;
                Map<String, Double> weights = new java.util.LinkedHashMap<>();
                double sum = 0.0;
                for (String compositeKey : composites.keySet()) {
                    Double value = composites.getDouble(compositeKey);
                    if (value == null || value <= 0 || value > 1) {
                        throw new ParamsException(
                            "ovr_weights: '" + key + "." + compositeKey + "' must be in (0, 1]");
                    }
                    weights.put(compositeKey, value);
                    sum += value;
                }
                if (Math.abs(sum - 1.0) > 1e-6) {
                    throw new ParamsException(
                        "ovr_weights: '" + key + "' weights sum to " + sum + ", must sum to 1.0");
                }
                result.put(key, unmodifiable(weights));
            }
        }
        return new OvrWeightsParams(unmodifiable(result));
    }

    // Map.copyOf randomizes iteration order per-JVM-process (ImmutableCollections
    // SALT32L). Ovr.weighted sums this map's entries via entrySet() -- floating-
    // point addition is not associative, so a randomized summation order can
    // round an OVR (and therefore the target-OVR convergence loop built on it)
    // to a different int in a different process, breaking --seed reproducibility
    // even though no RNG draw is involved here. Collections.unmodifiableMap over
    // a LinkedHashMap preserves TOML key order so the sum order is stable.
    private static <K, V> Map<K, V> unmodifiable(Map<K, V> source) {
        return java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(source));
    }
}
