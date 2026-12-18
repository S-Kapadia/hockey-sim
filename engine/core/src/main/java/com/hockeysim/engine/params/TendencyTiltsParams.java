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
        TomlArray array = toml.getArray("tendency_tilt");
        if (array == null) {
            throw new ParamsException("tendency_tilts: missing array 'tendency_tilt'");
        }
        List<TendencyTilt> tilts = new java.util.ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            TomlTable t = array.getTable(i);
            String archetypeLabel = t.getString("archetype");
            String tendency = t.getString("tendency");
            Double delta = t.getDouble("delta");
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
