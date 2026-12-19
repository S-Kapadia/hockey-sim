package com.hockeysim.engine.params;

import java.util.Map;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

public record FaPoolParams(
        int skaterCount,
        int goalieCount,
        int minAge,
        int maxAge,
        Map<String, Double> skaterTierWeight,
        Map<String, Double> goalieTierWeight) {

    public static FaPoolParams fromToml(TomlParseResult toml) {
        Long skaterCount = toml.getLong("skater_count");
        Long goalieCount = toml.getLong("goalie_count");
        Long minAge = toml.getLong("min_age");
        Long maxAge = toml.getLong("max_age");
        if (skaterCount == null || goalieCount == null || minAge == null || maxAge == null
                || skaterCount <= 0 || goalieCount <= 0 || minAge < 18 || maxAge > 45 || minAge > maxAge) {
            throw new ParamsException("fa_pool: missing/invalid top-level counts or age bounds");
        }
        return new FaPoolParams(
            skaterCount.intValue(), goalieCount.intValue(), minAge.intValue(), maxAge.intValue(),
            parseWeights(toml.getTable("skater_tier_weight"), "skater_tier_weight"),
            parseWeights(toml.getTable("goalie_tier_weight"), "goalie_tier_weight"));
    }

    private static Map<String, Double> parseWeights(TomlTable table, String context) {
        if (table == null) {
            throw new ParamsException("fa_pool: missing table '" + context + "'");
        }
        Map<String, Double> weights = new java.util.LinkedHashMap<>();
        double sum = 0.0;
        for (String key : table.keySet()) {
            Double value = getDoubleOrLong(table, key);
            if (value == null || value <= 0) {
                throw new ParamsException("fa_pool: '" + context + "." + key + "' must be > 0");
            }
            weights.put(key, value);
            sum += value;
        }
        if (Math.abs(sum - 1.0) > 1e-6) {
            throw new ParamsException("fa_pool: '" + context + "' weights sum to " + sum + ", must sum to 1.0");
        }
        return unmodifiable(weights);
    }

    // Map.copyOf randomizes iteration order per-JVM-process (ImmutableCollections
    // SALT32L). YearOneLeagueBuilder.weightedTier walks this map cumulatively, so
    // a randomized order would make the same RNG roll pick a different tier in a
    // different process, breaking --seed reproducibility. Collections.unmodifiableMap
    // over a LinkedHashMap preserves TOML key order.
    private static Map<String, Double> unmodifiable(Map<String, Double> source) {
        return java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(source));
    }

    private static Double getDoubleOrLong(TomlTable t, String key) {
        try {
            Double d = t.getDouble(key);
            if (d != null) {
                return d;
            }
        } catch (RuntimeException e) {
            // getDouble() throws if entry is not a double
        }
        try {
            Long l = t.getLong(key);
            if (l != null) {
                return (double) l;
            }
        } catch (RuntimeException e) {
            throw new ParamsException("fa_pool: '" + key + "' must be a number (integer or decimal)", e);
        }
        return null;
    }
}
