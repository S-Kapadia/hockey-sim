package com.hockeysim.engine.params;

import java.util.List;
import java.util.Map;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

public record DraftAgeTargetsParams(Map<String, Slot> slots, double growthPerYearMin, double growthPerYearMax) {

    public record Slot(int ovrAt18Min, int ovrAt18Max, int projectedPotentialMin, int projectedPotentialMax) {}

    private static final List<String> REQUIRED_SLOTS = List.of(
        "generational", "top_3", "rest_of_top_10", "late_1st", "round_2", "rounds_3_to_5", "rounds_6_to_7");

    public Slot slot(String key) {
        Slot slot = slots.get(key);
        if (slot == null) {
            throw new ParamsException("draft_age_targets: no slot '" + key + "'");
        }
        return slot;
    }

    public double growthPerYearMin() {
        return growthPerYearMin;
    }

    public double growthPerYearMax() {
        return growthPerYearMax;
    }

    public static DraftAgeTargetsParams fromToml(TomlParseResult toml) {
        Double growthMin = getDoubleOrLong(toml, "growth_per_year_min");
        Double growthMax = getDoubleOrLong(toml, "growth_per_year_max");
        if (growthMin == null || growthMax == null || growthMin <= 0 || growthMin > growthMax) {
            throw new ParamsException("draft_age_targets: invalid growth_per_year_min/max");
        }

        Map<String, Slot> slots = new java.util.LinkedHashMap<>();
        for (String key : REQUIRED_SLOTS) {
            TomlTable table = null;
            try {
                table = toml.getTable(key);
            } catch (org.tomlj.TomlInvalidTypeException e) {
                throw new ParamsException("draft_age_targets: slot '" + key + "' has wrong type (expected table)", e);
            }
            if (table == null) {
                throw new ParamsException("draft_age_targets: missing slot table '" + key + "'");
            }
            int ovrMin = requireInt(table, "ovr_at_18_min", key);
            int ovrMax = requireInt(table, "ovr_at_18_max", key);
            int ppMin = requireInt(table, "projected_potential_min", key);
            int ppMax = requireInt(table, "projected_potential_max", key);
            if (ovrMin > ovrMax || ppMin > ppMax || ovrMax > ppMin) {
                throw new ParamsException("draft_age_targets: slot '" + key + "' has inconsistent ranges");
            }
            slots.put(key, new Slot(ovrMin, ovrMax, ppMin, ppMax));
        }
        return new DraftAgeTargetsParams(Map.copyOf(slots), growthMin, growthMax);
    }

    private static int requireInt(TomlTable table, String key, String slotName) {
        Long value = null;
        try {
            value = table.getLong(key);
        } catch (org.tomlj.TomlInvalidTypeException e) {
            throw new ParamsException("draft_age_targets: '" + slotName + "." + key + "' has wrong type (expected integer)", e);
        }
        if (value == null || value < 0 || value > 100) {
            throw new ParamsException("draft_age_targets: '" + slotName + "." + key + "' must be in [0,100]");
        }
        return value.intValue();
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
        try {
            Long l = toml.getLong(key);
            if (l != null) {
                return (double) l;
            }
        } catch (org.tomlj.TomlInvalidTypeException e) {
            throw new ParamsException("draft_age_targets: '" + key + "' must be a number (integer or decimal)", e);
        }
        return null;
    }
}
