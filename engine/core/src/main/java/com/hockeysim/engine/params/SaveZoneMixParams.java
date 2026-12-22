package com.hockeysim.engine.params;

import java.util.LinkedHashMap;
import java.util.Map;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

/** Authored P(save zone | shot type, danger tier); Reality DB has no net-location field. */
public record SaveZoneMixParams(Map<String, double[]> probabilities) {
    public SaveZoneMixParams {
        Map<String,double[]> copy = new LinkedHashMap<>();
        probabilities.forEach((key, value) -> copy.put(key, value.clone()));
        probabilities = Map.copyOf(copy);
    }
    public double[] forShot(String type, String danger) {
        double[] value = probabilities.get(type.toLowerCase(java.util.Locale.ROOT) + "_" + danger.toLowerCase(java.util.Locale.ROOT));
        if (value == null) value = probabilities.get("default_" + danger.toLowerCase(java.util.Locale.ROOT));
        return value == null ? new double[]{0.20,0.20,0.20,0.20,0.20} : value.clone();
    }
    public static SaveZoneMixParams fromToml(TomlParseResult toml) {
        TomlTable table = toml.getTable("mix");
        if (table == null) throw new ParamsException("save_zone_mix: missing [mix]");
        Map<String,double[]> values = new LinkedHashMap<>();
        for (String key : table.keySet().stream().sorted().toList()) {
            TomlArray array = table.getArray(key);
            if (array == null || array.size() != 5) throw new ParamsException("save_zone_mix: " + key + " must have five values");
            double[] row = new double[5]; double sum = 0;
            for (int i=0;i<5;i++) {
                Double v = array.getDouble(i);
                if (v == null || !Double.isFinite(v) || v < .10 || v > 1) throw new ParamsException("save_zone_mix: each zone share must be at least 0.10 for " + key);
                row[i] = v; sum += v;
            }
            if (Math.abs(sum-1) > .001) throw new ParamsException("save_zone_mix: shares must sum to 1 for " + key);
            values.put(key, row);
        }
        return new SaveZoneMixParams(values);
    }
}
