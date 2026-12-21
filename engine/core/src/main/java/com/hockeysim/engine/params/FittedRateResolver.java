package com.hockeysim.engine.params;

import java.util.Map;
import java.util.HashSet;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.Consumer;

public final class FittedRateResolver {
    private FittedRateResolver() {}

    public static double resolve(String metric, String key, Map<String, BaseRatesParams.RateEntry> fitted,
            Map<String, String> parentByKey, long minimumSample, Double authoredDefault, Consumer<String> warning) {
        if (minimumSample < 0) {
            throw new IllegalArgumentException("minimumSample cannot be negative");
        }
        String candidate = key;
        Set<String> visited = new HashSet<>();
        while (candidate != null) {
            if (!visited.add(candidate)) {
                throw new ParamsException("cyclic parent categories for " + metric + "['" + key + "']");
            }
            BaseRatesParams.RateEntry entry = fitted.get(candidate);
            if (entry != null && entry.n() >= minimumSample) {
                if (!candidate.equals(key)) {
                    warning.accept("D2c " + metric + "['" + key + "'] fell back to parent '" + candidate + "'");
                }
                return entry.central();
            }
            candidate = parentByKey.get(candidate);
        }
        if (authoredDefault != null && Double.isFinite(authoredDefault) && authoredDefault >= 0) {
            warning.accept("D2c " + metric + "['" + key + "'] fell back to authored default " + authoredDefault);
            return authoredDefault;
        }
        throw new ParamsException("no fitted parent or authored default for " + metric + "['" + key + "']");
    }

    public static OptionalDouble find(String key, Map<String, BaseRatesParams.RateEntry> fitted, long minimumSample) {
        BaseRatesParams.RateEntry entry = fitted.get(key);
        if (entry == null || entry.n() < minimumSample) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(entry.central());
    }
}
