package com.hockeysim.engine.params;

import java.util.List;
import java.util.Set;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

public record TendencyTiltsParams(List<TendencyTilt> tilts) {

    public record TendencyTilt(String archetypeLabel, String tendency, double delta) {}

    private static final Set<String> VALID_TENDENCIES =
        Set.of("shoot_vs_pass", "activation", "physical_play", "depth", "puck_playing");

    public static TendencyTiltsParams fromToml(TomlParseResult toml) {
        TomlArray array = null;
        try {
            array = toml.getArray("tendency_tilt");
        } catch (org.tomlj.TomlInvalidTypeException e) {
            // getArray() throws if entry is not an array
        }
        if (array == null) {
            throw new ParamsException("tendency_tilts: 'tendency_tilt' has the wrong type");
        }
        List<TendencyTilt> tilts = new java.util.ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            TomlTable t = null;
            try {
                t = array.getTable(i);
            } catch (org.tomlj.TomlInvalidTypeException e) {
                // getTable() throws if element is not a table
            }
            if (t == null) {
                throw new ParamsException("tendency_tilts: tendency_tilt[" + i + "] must be a table");
            }
            String archetypeLabel = null;
            String tendency = null;
            Double delta = null;
            try {
                archetypeLabel = t.getString("archetype");
            } catch (org.tomlj.TomlInvalidTypeException e) {
                // getString() throws if entry is not a string
            }
            try {
                tendency = t.getString("tendency");
            } catch (org.tomlj.TomlInvalidTypeException e) {
                // getString() throws if entry is not a string
            }
            try {
                delta = t.getDouble("delta");
            } catch (org.tomlj.TomlInvalidTypeException e) {
                // getDouble() throws if entry is not a double
            }
            if (archetypeLabel == null || tendency == null || delta == null || delta < -1 || delta > 1) {
                throw new ParamsException("tendency_tilts: tendency_tilt[" + i + "] malformed");
            }
            if (!VALID_TENDENCIES.contains(tendency)) {
                throw new ParamsException(
                    "tendency_tilts: tendency_tilt[" + i + "].tendency '" + tendency + "' is not a real tendency name");
            }
            tilts.add(new TendencyTilt(archetypeLabel, tendency, delta));
        }
        return new TendencyTiltsParams(List.copyOf(tilts));
    }
}
