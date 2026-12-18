package com.hockeysim.engine.params;

import java.util.Map;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

public record ArchetypeSharesParams(Map<String, Map<String, Double>> sharesByPositionKey) {

    public Map<String, Double> shares(String positionKey) {
        Map<String, Double> shares = sharesByPositionKey.get(positionKey);
        if (shares == null) {
            throw new ParamsException("archetype_shares: no entry for position '" + positionKey + "'");
        }
        return shares;
    }

    public static ArchetypeSharesParams fromToml(TomlParseResult toml) {
        Map<String, Map<String, Double>> result = new java.util.LinkedHashMap<>();
        for (String positionKey : java.util.List.of("C", "LW", "RW", "D", "G")) {
            TomlTable table = null;
            try {
                table = toml.getTable(positionKey);
            } catch (org.tomlj.TomlInvalidTypeException e) {
                // getTable() throws if entry is not a table
            }
            if (table == null) {
                throw new ParamsException("archetype_shares: '" + positionKey + "' has the wrong type");
            }
            Map<String, Double> shares = new java.util.LinkedHashMap<>();
            double sum = 0.0;
            for (String archetypeLabel : table.keySet()) {
                Double share = null;
                try {
                    share = table.getDouble(archetypeLabel);
                } catch (org.tomlj.TomlInvalidTypeException e) {
                    // getDouble() throws if entry is not a double
                }
                if (share == null || share < 0 || share > 100) {
                    throw new ParamsException(
                        "archetype_shares: '" + positionKey + "." + archetypeLabel + "' must be in [0, 100]");
                }
                shares.put(archetypeLabel, share);
                sum += share;
            }
            if (Math.abs(sum - 100.0) > 0.5) {
                throw new ParamsException(
                    "archetype_shares: '" + positionKey + "' shares sum to " + sum + ", expected ~100");
            }
            result.put(positionKey, Map.copyOf(shares));
        }
        return new ArchetypeSharesParams(Map.copyOf(result));
    }
}
