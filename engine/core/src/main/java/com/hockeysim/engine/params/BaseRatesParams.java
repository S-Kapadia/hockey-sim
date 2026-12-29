package com.hockeysim.engine.params;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public record BaseRatesParams(
        Map<String, RateEntry> shotAttemptsPer60,
        Map<String, RateEntry> blockedShare,
        Map<String, RateEntry> missedShare,
        Map<String, RateEntry> defenderAttemptShare,
        Map<String, RateEntry> dangerTierShare,
        Map<String, RateEntry> shotTypeMix,
        Map<String, RateEntry> goalRatePerTier,
        Map<String, RateEntry> reboundRateAfterSave,
        Map<String, RateEntry> assistedGoalShare,
        Map<String, RateEntry> defenderPrimaryAssistShare,
        Map<String, RateEntry> defenderSecondaryAssistShare,
        Map<String, RateEntry> primaryAssistShare,
        Map<String, RateEntry> assistsPerGoal,
        Map<String, RateEntry> faceoffsPerGame,
        Map<String, RateEntry> faceoffZoneMix,
        Map<String, RateEntry> penaltiesPer60,
        Map<String, RateEntry> penaltyTypeMix,
        Map<String, RateEntry> ppOpportunitiesPerTeamGame,
        Map<String, RateEntry> ppConversionRate,
        Map<String, RateEntry> fightsPerGame,
        Map<String, RateEntry> otherEventsPer60,
        Map<String, RateEntry> emptyNetAttemptsPer60,
        Map<String, RateEntry> emptyNetGoalRate,
        Map<String, RateEntry> meanShiftSeconds,
        Map<String, RateEntry> calibrationTargets,
        Set<String> missingStates,
        Set<String> missingRange) {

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
        JsonNode blockMiss = require(root, "block_miss_share", null);
        Map<String, RateEntry> blocked = new LinkedHashMap<>(parseRateMap(
            require(blockMiss, "blocked_share", "block_miss_share"), "block_miss_share.blocked_share", true));
        Map<String, RateEntry> missed = new LinkedHashMap<>(parseRateMap(
            require(blockMiss, "missed_share", "block_miss_share"), "block_miss_share.missed_share", true));
        if (blockMiss.has("blocked_share_by_position")) {
            mergePositionAttemptShares(blocked, parseRateMap(blockMiss.get("blocked_share_by_position"),
                "block_miss_share.blocked_share_by_position", true));
        }
        if (blockMiss.has("missed_share_by_position")) {
            mergePositionAttemptShares(missed, parseRateMap(blockMiss.get("missed_share_by_position"),
                "block_miss_share.missed_share_by_position", true));
        }
        Map<String, RateEntry> defenderShare = parseRateMap(
            require(root, "d_share_of_attempts", null), "d_share_of_attempts", true);
        JsonNode danger = require(root, "danger_tiers", null);
        Map<String, RateEntry> tierShare = parseRateMap(
            require(danger, "share_per_tier", "danger_tiers"), "danger_tiers.share_per_tier", true);
        if (danger.has("share_per_tier_by_position")) {
            tierShare = new LinkedHashMap<>(tierShare);
            tierShare.putAll(parseRateMap(danger.get("share_per_tier_by_position"),
                "danger_tiers.share_per_tier_by_position", true));
        }
        Map<String, RateEntry> shotTypeMix = danger.has("shot_type_mix_by_position")
            ? parseRateMap(danger.get("shot_type_mix_by_position"), "danger_tiers.shot_type_mix_by_position", true)
            : Map.of();
        Map<String, RateEntry> goalRates = new LinkedHashMap<>(parseRateMap(
            require(danger, "goal_rate_per_tier", "danger_tiers"), "danger_tiers.goal_rate_per_tier", true));
        if (danger.has("goal_rate_per_tier_by_position")) goalRates.putAll(parseRateMap(
            danger.get("goal_rate_per_tier_by_position"), "danger_tiers.goal_rate_per_tier_by_position", true));
        Map<String, RateEntry> rebounds = parseRateMap(
            require(danger, "rebound_rate_after_save", "danger_tiers"),
            "danger_tiers.rebound_rate_after_save", true);
        JsonNode assists = require(root, "assists", null);
        Map<String, RateEntry> assisted = parseRateMap(require(assists, "assisted_goal_share", "assists"), "assists.assisted_goal_share", true);
        Map<String, RateEntry> dPrimary = parseRateMap(require(assists, "d_share_of_primary_assists", "assists"), "assists.d_share_of_primary_assists", true);
        Map<String, RateEntry> dSecondary = parseRateMap(require(assists, "d_share_of_secondary_assists", "assists"), "assists.d_share_of_secondary_assists", true);
        Map<String, RateEntry> primaryShare = parseRateMap(require(assists, "primary_share_of_assists", "assists"), "assists.primary_share_of_assists", true);
        Map<String, RateEntry> totalAssists = parseRateMap(require(assists, "assists_per_goal", "assists"), "assists.assists_per_goal", false);
        JsonNode faceoffs = require(root, "faceoffs", null);
        Map<String, RateEntry> faceoffCount = parseRateMap(require(faceoffs, "faceoffs_per_game_total", "faceoffs"), "faceoffs.faceoffs_per_game_total", false);
        Map<String, RateEntry> zoneMix = parseRateMap(require(faceoffs, "zone_mix", "faceoffs"), "faceoffs.zone_mix", true);
        JsonNode penalties = require(root, "penalties", null);
        Map<String, RateEntry> penaltyRates = parseRateMap(require(penalties, "penalties_per_60_by_state", "penalties"), "penalties.penalties_per_60_by_state", false);
        Map<String, RateEntry> penaltyMix = parseRateMap(require(penalties, "penalty_type_mix", "penalties"), "penalties.penalty_type_mix", true);
        Map<String, RateEntry> ppOps = parseRateMap(require(penalties, "pp_opportunities_per_team_per_game", "penalties"), "penalties.pp_opportunities_per_team_per_game", false);
        Map<String, RateEntry> ppConversion = penalties.has("pp_conversion_rate")
            ? parseRateMap(penalties.get("pp_conversion_rate"), "penalties.pp_conversion_rate", true) : Map.of();
        Map<String, RateEntry> fights = parseRateMap(require(penalties, "fights_per_game_league_wide", "penalties"), "penalties.fights_per_game_league_wide", false);
        Map<String, RateEntry> otherEvents = parseRateMap(require(root, "other_events_per_60", null), "other_events_per_60", false);
        JsonNode emptyNet = require(root, "empty_net", null);
        Map<String, RateEntry> enAttempts = parseRateMap(require(emptyNet, "six_v_five_attempts_per_60", "empty_net"), "empty_net.six_v_five_attempts_per_60", false);
        Map<String, RateEntry> enGoals = parseRateMap(require(emptyNet, "en_goal_rate_per_attempt", "empty_net"), "empty_net.en_goal_rate_per_attempt", true);
        JsonNode shifts = require(root, "shift_lengths", null);
        Map<String, RateEntry> meanShift = parseRateMap(require(shifts, "mean_shift_seconds", "shift_lengths"),
            "shift_lengths.mean_shift_seconds", false);
        JsonNode calibration = root.get("calibration_targets");
        Map<String, RateEntry> calibrationTargets = calibration == null ? new LinkedHashMap<>()
            : new LinkedHashMap<>(parseRateMap(calibration, "calibration_targets", false));
        if (calibration != null) addScalarSpreadTargets(calibration.get("team_game_spread"), calibrationTargets);
        return new BaseRatesParams(Map.copyOf(entries), blocked, missed, defenderShare, tierShare, shotTypeMix, goalRates, rebounds,
            assisted, dPrimary, dSecondary, primaryShare, totalAssists, faceoffCount, zoneMix, penaltyRates, penaltyMix,
            ppOps, ppConversion, fights, otherEvents, enAttempts, enGoals, meanShift, calibrationTargets,
            Set.copyOf(missingStates), Set.copyOf(missingRange));
    }

    private static void mergePositionAttemptShares(Map<String, RateEntry> destination,
            Map<String, RateEntry> positionRates) {
        for (Map.Entry<String, RateEntry> entry : positionRates.entrySet()) {
            String key = entry.getKey();
            int split = key.lastIndexOf('/');
            if (split <= 0 || split == key.length() - 1) continue;
            String state = key.substring(0, split);
            destination.put(key, entry.getValue());
            destination.putIfAbsent(state, destination.get(state));
        }
    }

    private static void addScalarSpreadTargets(JsonNode spread, Map<String, RateEntry> targets) {
        if (spread == null || !spread.isObject()) return;
        Iterator<String> metrics = spread.fieldNames();
        while (metrics.hasNext()) {
            String metric = metrics.next();
            JsonNode fields = spread.get(metric);
            if (fields == null || !fields.isObject()) continue;
            Iterator<String> names = fields.fieldNames();
            while (names.hasNext()) {
                String name = names.next();
                JsonNode value = fields.get(name);
                if (value.isNumber()) {
                    targets.put("team_game_spread/" + metric + "/" + name,
                        new RateEntry(value.asDouble(), Optional.empty(), 1));
                }
            }
        }
    }

    private static Map<String, RateEntry> parseRateMap(JsonNode node, String context, boolean share) {
        Map<String, RateEntry> entries = new LinkedHashMap<>();
        flattenRateMap(node, "", context, share, entries);
        return Map.copyOf(entries);
    }

    private static void flattenRateMap(JsonNode node, String path, String context, boolean share,
            Map<String, RateEntry> entries) {
        if (node.isObject() && node.has("central")) {
            JsonNode central = node.get("central");
            if (central == null || central.isNull()) return;
            double value = requireDouble(node, "central", context + "/" + path);
            if (value < 0 || (share && value > 1)) {
                throw new ParamsException(context + ": '" + path + "'.central is out of range: " + value);
            }
            long n = node.has("n") ? requireLong(node, "n", context + "/" + path)
                : requireLong(node, "n_seasons", context + "/" + path);
            if (n <= 0) throw new ParamsException(context + ": '" + path + "'.n must be positive, got " + n);
            JsonNode rangeNode = node.get("range");
            Optional<Range> range = rangeNode == null || rangeNode.isNull()
                ? Optional.empty() : Optional.of(requireRange(node, context + "/" + path));
            if (share && range.isPresent() && (range.get().low() < 0 || range.get().high() > 1)) {
                throw new ParamsException(context + ": '" + path + "'.range must be within [0, 1]");
            }
            entries.put(path, new RateEntry(value, range, n));
            return;
        }
        if (node.isObject()) {
            Iterator<String> fields = node.fieldNames();
            while (fields.hasNext()) {
                String child = fields.next();
                flattenRateMap(node.get(child), path.isEmpty() ? child : path + "/" + child, context, share, entries);
            }
        } else if (node.isNumber()) {
            entries.put(path, new RateEntry(node.asDouble(), Optional.empty(), 1));
        }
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
