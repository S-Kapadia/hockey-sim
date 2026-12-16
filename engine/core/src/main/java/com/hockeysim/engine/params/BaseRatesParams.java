package com.hockeysim.engine.params;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public record BaseRatesParams(
        Map<String, RateEntry> shotAttemptsPer60, Set<String> missingStates, Set<String> missingRange) {

    public record Range(double low, double high) {}

    public record RateEntry(double central, Optional<Range> range, long n) {}

    public static BaseRatesParams fromJson(JsonNode root) {
        JsonNode node = require(root, "shot_attempts_per_60", null);
        Map<String, RateEntry> entries = new LinkedHashMap<>();
        Set<String> missingStates = new LinkedHashSet<>();
        Set<String> missingRange = new LinkedHashSet<>();

        Iterator<String> fieldNames = node.fieldNames();
        while (fieldNames.hasNext()) {
            String key = fieldNames.next();
            JsonNode entry = node.get(key);

            JsonNode centralNode = entry.get("central");
            JsonNode rangeNode = entry.get("range");
            boolean centralMissing = centralNode == null || centralNode.isNull();
            boolean rangeMissing = rangeNode == null || rangeNode.isNull();

            if (centralMissing && rangeMissing) {
                // No usable estimate at all for this game state (e.g.
                // 3v3/leading -- too few shot attempts across every season
                // to fit anything). Not an error: exclude it and record why.
                missingStates.add(key);
                continue;
            }
            if (centralMissing) {
                // A range with no central point estimate isn't a shape the
                // D2c fit is documented to produce -- this is malformed, not
                // a known sparse-data case.
                throw new ParamsException("base_rates: '" + key + "' has a range but no central value");
            }

            double central = requireDouble(entry, "central", key);
            if (central < 0) {
                throw new ParamsException("base_rates: '" + key + "'.central must be non-negative, got " + central);
            }
            long n = requireLong(entry, "n", key);
            if (n <= 0) {
                throw new ParamsException("base_rates: '" + key + "'.n must be positive, got " + n);
            }

            if (rangeMissing) {
                // Pooled estimate exists but D2c couldn't compute a
                // season-by-season min/max band for it. Concretely, for
                // empty_net/tied (n=14029) and empty_net/trailing (n=10670)
                // -- the two states this currently applies to --
                // tooling/fits/src/fits/base_rates.py's agg() only counts a
                // season's rate toward the range if that season's OWN pooled
                // ice time in the state clears min_den=3600 seconds (60
                // minutes); the pooled central only needs the 7-season TOTAL
                // to clear that bar. An empty net while the score is tied,
                // or right as a trailing team pulls its goalie, is rare
                // enough that no single season's ice time in either state
                // reaches 60 minutes on its own (n_seasons=0 in the fitted
                // JSON), even though all 7 seasons combined do. Keep the
                // point estimate, mark the range as absent rather than
                // inventing one.
                missingRange.add(key);
                entries.put(key, new RateEntry(central, Optional.empty(), n));
                continue;
            }

            Range range = requireRange(entry, key);
            if (!(range.low() <= central && central <= range.high())) {
                throw new ParamsException(
                    "base_rates: '" + key + "'.central (" + central + ") is outside its range ["
                        + range.low() + ", " + range.high() + "]");
            }

            entries.put(key, new RateEntry(central, Optional.of(range), n));
        }
        return new BaseRatesParams(Map.copyOf(entries), Set.copyOf(missingStates), Set.copyOf(missingRange));
    }

    private static Range requireRange(JsonNode entry, String key) {
        JsonNode range = require(entry, "range", key);
        if (!range.isArray() || range.size() != 2) {
            throw new ParamsException("base_rates: '" + key + "'.range must be a 2-element array");
        }
        if (!range.get(0).isNumber() || !range.get(1).isNumber()) {
            throw new ParamsException("base_rates: '" + key + "'.range elements must be numbers");
        }
        return new Range(range.get(0).asDouble(), range.get(1).asDouble());
    }

    private static JsonNode require(JsonNode node, String field, String context) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            throw new ParamsException(
                "base_rates: missing required field '" + field + "'"
                    + (context != null ? " in '" + context + "'" : ""));
        }
        return value;
    }

    private static double requireDouble(JsonNode node, String field, String context) {
        JsonNode value = require(node, field, context);
        if (!value.isNumber()) {
            throw new ParamsException(
                "base_rates: '" + field + "' in '" + context + "' must be a number, got " + value.getNodeType());
        }
        return value.asDouble();
    }

    private static long requireLong(JsonNode node, String field, String context) {
        JsonNode value = require(node, field, context);
        if (!value.isIntegralNumber()) {
            throw new ParamsException(
                "base_rates: '" + field + "' in '" + context + "' must be an integer, got " + value.getNodeType());
        }
        return value.asLong();
    }
}
