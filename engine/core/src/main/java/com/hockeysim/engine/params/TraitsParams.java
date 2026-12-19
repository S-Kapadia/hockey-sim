package com.hockeysim.engine.params;

import java.util.List;
import java.util.Map;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

public record TraitsParams(
        Map<String, Distribution> distributions,
        List<Correlation> correlations,
        List<RatingCorrelation> ratingCorrelations,
        List<TendencyCorrelation> tendencyCorrelations,
        List<ArchetypeTilt> archetypeTilts) {

    public record Distribution(double mean, double sd, boolean rightSkewed) {}

    public record Correlation(String a, String b, double rho) {}

    public record RatingCorrelation(String trait, String rating, double rho) {}

    public record TendencyCorrelation(String trait, String tendency, double rho) {}

    public record ArchetypeTilt(String archetypeLabel, String trait, int delta) {}

    public Distribution distribution(String trait) {
        Distribution d = distributions.get(trait);
        if (d == null) {
            throw new ParamsException("traits: no distribution for '" + trait + "'");
        }
        return d;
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
            throw new ParamsException("traits: '" + key + "' must be a number (integer or decimal)", e);
        }
        return null;
    }

    public static TraitsParams fromToml(TomlParseResult toml) {
        TomlTable traitTable = toml.getTable("trait");
        if (traitTable == null) {
            throw new ParamsException("traits: missing table 'trait'");
        }
        Map<String, Distribution> distributions = new java.util.LinkedHashMap<>();
        for (String name : traitTable.keySet()) {
            TomlTable t = null;
            try {
                t = traitTable.getTable(name);
            } catch (org.tomlj.TomlInvalidTypeException e) {
                // getTable() throws if entry is not a table
            }
            if (t == null) {
                throw new ParamsException("traits: 'trait." + name + "' must be a table");
            }
            Double mean = getDoubleOrLong(t, "mean");
            Double sd = getDoubleOrLong(t, "sd");
            if (mean == null || sd == null || sd <= 0) {
                throw new ParamsException("traits: 'trait." + name + "' needs mean and a positive sd");
            }
            boolean rightSkewed = Boolean.TRUE.equals(t.getBoolean("right_skewed"));
            distributions.put(name, new Distribution(mean, sd, rightSkewed));
        }

        List<Correlation> correlations = new java.util.ArrayList<>();
        TomlArray array = toml.getArray("correlation");
        if (array != null) {
            for (int i = 0; i < array.size(); i++) {
                TomlTable c = array.getTable(i);
                String a = c.getString("a");
                String b = c.getString("b");
                Double rho = getDoubleOrLong(c, "rho");
                if (a == null || b == null || rho == null || rho < -1 || rho > 1) {
                    throw new ParamsException("traits: correlation[" + i + "] malformed");
                }
                correlations.add(new Correlation(a, b, rho));
            }
        }

        List<RatingCorrelation> ratingCorrelations = new java.util.ArrayList<>();
        TomlArray ratingArray = toml.getArray("trait_rating_correlation");
        if (ratingArray != null) {
            for (int i = 0; i < ratingArray.size(); i++) {
                TomlTable c = ratingArray.getTable(i);
                String trait = c.getString("trait");
                String rating = c.getString("rating");
                Double rho = getDoubleOrLong(c, "rho");
                if (trait == null || rating == null || rho == null || rho < -1 || rho > 1) {
                    throw new ParamsException("traits: trait_rating_correlation[" + i + "] malformed");
                }
                if (!distributions.containsKey(trait)) {
                    throw new ParamsException(
                        "traits: trait_rating_correlation[" + i + "] references unknown trait '" + trait + "'");
                }
                ratingCorrelations.add(new RatingCorrelation(trait, rating, rho));
            }
        }

        List<TendencyCorrelation> tendencyCorrelations = new java.util.ArrayList<>();
        TomlArray tendencyArray = toml.getArray("trait_tendency_correlation");
        if (tendencyArray != null) {
            for (int i = 0; i < tendencyArray.size(); i++) {
                TomlTable c = tendencyArray.getTable(i);
                String trait = c.getString("trait");
                String tendency = c.getString("tendency");
                Double rho = getDoubleOrLong(c, "rho");
                if (trait == null || tendency == null || rho == null || rho < -1 || rho > 1) {
                    throw new ParamsException("traits: trait_tendency_correlation[" + i + "] malformed");
                }
                if (!distributions.containsKey(trait)) {
                    throw new ParamsException(
                        "traits: trait_tendency_correlation[" + i + "] references unknown trait '" + trait + "'");
                }
                tendencyCorrelations.add(new TendencyCorrelation(trait, tendency, rho));
            }
        }

        List<ArchetypeTilt> archetypeTilts = new java.util.ArrayList<>();
        TomlArray tiltArray = toml.getArray("archetype_tilt");
        if (tiltArray != null) {
            for (int i = 0; i < tiltArray.size(); i++) {
                TomlTable t = tiltArray.getTable(i);
                String archetypeLabel = t.getString("archetype");
                String trait = t.getString("trait");
                Long delta = t.getLong("delta");
                if (archetypeLabel == null || trait == null || delta == null || delta < -30 || delta > 30) {
                    throw new ParamsException("traits: archetype_tilt[" + i + "] malformed");
                }
                if (!distributions.containsKey(trait)) {
                    throw new ParamsException(
                        "traits: archetype_tilt[" + i + "] references unknown trait '" + trait + "'");
                }
                archetypeTilts.add(new ArchetypeTilt(archetypeLabel, trait, delta.intValue()));
            }
        }

        return new TraitsParams(
            unmodifiable(distributions), List.copyOf(correlations), List.copyOf(ratingCorrelations),
            List.copyOf(tendencyCorrelations), List.copyOf(archetypeTilts));
    }

    // Map.copyOf randomizes iteration order per-JVM-process (ImmutableCollections
    // SALT32L). TraitsSampler iterates this map's keySet() to decide which
    // nextGaussian() draw lands on which named trait, so a randomized order would
    // make the same RNG draws produce different trait values in a different
    // process, breaking --seed reproducibility. Collections.unmodifiableMap over a
    // LinkedHashMap preserves TOML key order.
    private static Map<String, Distribution> unmodifiable(Map<String, Distribution> source) {
        return java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(source));
    }
}
