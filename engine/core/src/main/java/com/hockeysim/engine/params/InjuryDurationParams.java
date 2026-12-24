package com.hockeysim.engine.params;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

/** Authored placeholder injury-duration distribution, pending D2 fitting and E4. */
public record InjuryDurationParams(boolean placeholder, String sourceNote, List<DurationBand> bands) {
    public InjuryDurationParams {
        if (!placeholder) throw new ParamsException("injury_duration: this authored model must be marked as a placeholder");
        if (sourceNote == null || sourceNote.isBlank()) throw new ParamsException("injury_duration: source_note is required");
        bands = List.copyOf(bands);
        if (bands.isEmpty() || Math.abs(bands.stream().mapToDouble(DurationBand::weight).sum() - 1) > 1e-9) {
            throw new ParamsException("injury_duration: duration band weights must sum to 1");
        }
    }

    public static InjuryDurationParams fromToml(TomlParseResult toml) {
        Boolean placeholder = toml.getBoolean("placeholder");
        String note = toml.getString("source_note");
        TomlArray array = toml.getArray("duration_band");
        if (placeholder == null || note == null || array == null) throw new ParamsException("injury_duration: missing required values");
        List<DurationBand> bands = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            TomlTable band = array.getTable(i);
            if (band == null) throw new ParamsException("injury_duration: duration_band entries must be tables");
            Double weight = band.getDouble("weight");
            Long min = band.getLong("min_days"), max = band.getLong("max_days");
            if (weight == null || min == null || max == null) throw new ParamsException("injury_duration: invalid band entry");
            bands.add(new DurationBand(weight, Math.toIntExact(min), Math.toIntExact(max)));
        }
        return new InjuryDurationParams(placeholder, note, bands);
    }

    public int sampleDays(RandomGenerator random) {
        double draw = random.nextDouble();
        for (DurationBand band : bands) {
            if (draw < band.weight()) return random.nextInt(band.minDays(), band.maxDays() + 1);
            draw -= band.weight();
        }
        DurationBand last = bands.getLast();
        return random.nextInt(last.minDays(), last.maxDays() + 1);
    }

    public record DurationBand(double weight, int minDays, int maxDays) {
        public DurationBand {
            if (!Double.isFinite(weight) || weight <= 0 || minDays < 1 || maxDays < minDays) {
                throw new ParamsException("injury_duration: invalid duration band");
            }
        }
    }
}
