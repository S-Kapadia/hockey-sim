package com.hockeysim.engine.params;

import java.util.List;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;

public record JerseyNumbersParams(List<Integer> popularNumbers, double popularProbability) {

    public static JerseyNumbersParams fromToml(TomlParseResult toml) {
        TomlArray array = toml.getArray("popular_numbers");
        Double probability = toml.getDouble("popular_probability");
        if (array == null || probability == null || probability < 0 || probability > 1) {
            throw new ParamsException("jersey_numbers: missing/invalid 'popular_numbers' or 'popular_probability'");
        }
        List<Integer> numbers = new java.util.ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            long n = array.getLong(i);
            if (n < 1 || n > 99) {
                throw new ParamsException("jersey_numbers: popular_numbers[" + i + "]=" + n + " out of [1,99]");
            }
            numbers.add((int) n);
        }
        return new JerseyNumbersParams(List.copyOf(numbers), probability);
    }
}
