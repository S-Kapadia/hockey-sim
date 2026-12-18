package com.hockeysim.engine.params;

import java.util.Map;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

public record DraftValueProxyParams(Map<String, RoundRange> skaterTiers, Map<String, RoundRange> goalieTiers) {

    public record RoundRange(int minRound, int maxRound, double udfaProbability) {}

    public RoundRange skaterTier(String tier) {
        RoundRange r = skaterTiers.get(tier);
        if (r == null) {
            throw new ParamsException("draft_value_proxy: no skater tier '" + tier + "'");
        }
        return r;
    }

    public RoundRange goalieTier(String tier) {
        RoundRange r = goalieTiers.get(tier);
        if (r == null) {
            throw new ParamsException("draft_value_proxy: no goalie tier '" + tier + "'");
        }
        return r;
    }

    public static DraftValueProxyParams fromToml(TomlParseResult toml) {
        return new DraftValueProxyParams(
            parseTable(toml.getTable("tier"), "tier"),
            parseTable(toml.getTable("goalie_tier"), "goalie_tier"));
    }

    private static Map<String, RoundRange> parseTable(TomlTable table, String context) {
        if (table == null) {
            throw new ParamsException("draft_value_proxy: missing table '" + context + "'");
        }
        Map<String, RoundRange> result = new java.util.LinkedHashMap<>();
        for (String tierName : table.keySet()) {
            TomlTable t = null;
            try {
                t = table.getTable(tierName);
            } catch (org.tomlj.TomlInvalidTypeException e) {
                // getTable() throws if entry is not a table
            }
            if (t == null) {
                throw new ParamsException("draft_value_proxy: '" + context + "." + tierName + "' must be a table");
            }
            Long minRound = t.getLong("min_round");
            Long maxRound = t.getLong("max_round");
            Double udfa = getDoubleOrLong(t, "udfa_probability");
            if (minRound == null || maxRound == null || udfa == null
                    || minRound < 1 || maxRound > 7 || minRound > maxRound || udfa < 0 || udfa > 1) {
                throw new ParamsException("draft_value_proxy: '" + context + "." + tierName + "' malformed");
            }
            result.put(tierName, new RoundRange(minRound.intValue(), maxRound.intValue(), udfa));
        }
        return Map.copyOf(result);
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
            throw new ParamsException("draft_value_proxy: '" + key + "' must be a number (integer or decimal)", e);
        }
        return null;
    }
}
