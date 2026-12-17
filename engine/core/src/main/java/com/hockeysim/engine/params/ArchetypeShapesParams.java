package com.hockeysim.engine.params;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

public record ArchetypeShapesParams(
        Map<String, Map<String, Integer>> deltasByArchetypeKey,
        Map<String, List<String>> peakRatingsByArchetypeKey) {

    // Individual rating field names, by player group, that peak_ratings entries
    // must resolve to -- kept here (not re-derived from SkaterRatings/GoalieRatings
    // reflectively) so this file can fail fast on a typo without a model dependency.
    private static final Set<String> SKATER_RATING_NAMES = Set.of(
        "top_speed", "acceleration", "agility", "balance", "stamina",
        "stickhandling", "puck_protection", "hand_eye",
        "passing_accuracy", "vision",
        "wrist_shot_accuracy", "release", "slap_shot_power", "slap_shot_accuracy",
        "offensive_awareness", "defensive_positioning", "poise",
        "stick_checking", "shot_blocking", "gap_control",
        "strength", "body_checking", "fighting",
        "faceoffs");

    private static final Set<String> GOALIE_RATING_NAMES = Set.of(
        "angles", "tracking",
        "glove_high", "glove_low", "blocker_high", "blocker_low", "five_hole",
        "lateral_movement", "recovery",
        "rebound_control", "puck_handling",
        "breakaways",
        "stamina", "poise");

    public int delta(String archetypeKey, String group) {
        Map<String, Integer> groups = deltasByArchetypeKey.get(archetypeKey);
        if (groups == null) {
            throw new ParamsException("archetype_shapes: no shape for '" + archetypeKey + "'");
        }
        Integer value = groups.get(group);
        if (value == null) {
            throw new ParamsException(
                "archetype_shapes: '" + archetypeKey + "' has no '" + group + "' group");
        }
        return value;
    }

    public List<String> peakRatings(String archetypeKey) {
        List<String> ratings = peakRatingsByArchetypeKey.get(archetypeKey);
        if (ratings == null) {
            throw new ParamsException("archetype_shapes: no peak_ratings for '" + archetypeKey + "'");
        }
        return ratings;
    }

    public static ArchetypeShapesParams fromToml(TomlParseResult toml) {
        Map<String, Map<String, Integer>> deltas = new java.util.LinkedHashMap<>();
        Map<String, List<String>> peakRatings = new java.util.LinkedHashMap<>();

        for (String positionGroup : java.util.List.of("forward", "defense", "goalie")) {
            TomlTable table = toml.getTable(positionGroup);
            if (table == null) {
                throw new ParamsException("archetype_shapes: missing table '" + positionGroup + "'");
            }
            Set<String> validRatingNames = positionGroup.equals("goalie") ? GOALIE_RATING_NAMES : SKATER_RATING_NAMES;

            for (String archetypeName : table.keySet()) {
                TomlTable shape = table.getTable(archetypeName);
                if (shape == null) {
                    throw new ParamsException(
                        "archetype_shapes: '" + positionGroup + "." + archetypeName + "' must be a table");
                }
                String key = positionGroup + "." + archetypeName;
                Map<String, Integer> groups = new java.util.LinkedHashMap<>();
                for (String groupKey : shape.keySet()) {
                    if (groupKey.equals("peak_ratings")) {
                        continue;
                    }
                    Long value = shape.getLong(groupKey);
                    if (value == null || value < -18 || value > 18) {
                        throw new ParamsException(
                            "archetype_shapes: '" + key + "." + groupKey + "' must be an integer in [-18, 18]");
                    }
                    groups.put(groupKey, value.intValue());
                }
                deltas.put(key, Map.copyOf(groups));

                TomlArray peakArray = shape.getArray("peak_ratings");
                if (peakArray == null) {
                    throw new ParamsException("archetype_shapes: '" + key + "' is missing 'peak_ratings'");
                }
                List<String> peaks = new java.util.ArrayList<>();
                for (int i = 0; i < peakArray.size(); i++) {
                    String ratingName = peakArray.getString(i);
                    if (!validRatingNames.contains(ratingName)) {
                        throw new ParamsException(
                            "archetype_shapes: '" + key + ".peak_ratings[" + i + "]' = '" + ratingName
                                + "' is not a real " + positionGroup + " rating name");
                    }
                    peaks.add(ratingName);
                }
                peakRatings.put(key, List.copyOf(peaks));
            }
        }
        return new ArchetypeShapesParams(Map.copyOf(deltas), Map.copyOf(peakRatings));
    }
}
