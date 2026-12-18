package com.hockeysim.engine.params;

import org.tomlj.TomlParseResult;

public record SizeSpreadParams(double heightCmSd, double weightKgSd) {

    public static SizeSpreadParams fromToml(TomlParseResult toml) {
        Double heightSd = getDoubleOrLong(toml, "height_cm_sd");
        Double weightSd = getDoubleOrLong(toml, "weight_kg_sd");
        if (heightSd == null || weightSd == null || heightSd <= 0 || weightSd <= 0) {
            throw new ParamsException("size_spread: 'height_cm_sd' and 'weight_kg_sd' must both be positive");
        }
        return new SizeSpreadParams(heightSd, weightSd);
    }

    private static Double getDoubleOrLong(TomlParseResult toml, String key) {
        try {
            Double d = toml.getDouble(key);
            if (d != null) {
                return d;
            }
        } catch (org.tomlj.TomlInvalidTypeException e) {
            // getDouble() throws if entry is not a double
        }
        Long l = toml.getLong(key);
        if (l != null) {
            return (double) l;
        }
        return null;
    }
}
