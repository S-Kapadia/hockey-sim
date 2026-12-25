package com.hockeysim.engine.params;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.nio.file.Path;
import java.util.function.Supplier;

public final class RosterTemplatesParams {
    private final Map<String, List<RosterSlot>> teams;
    private final Supplier<RosterTemplatesParams> loader;
    private volatile RosterTemplatesParams cached;
    public RosterTemplatesParams(Map<String, List<RosterSlot>> teams) { this.teams = teams; this.loader = null; }
    private RosterTemplatesParams(Supplier<RosterTemplatesParams> loader) { this.teams = null; this.loader = loader; }
    public Map<String, List<RosterSlot>> teams() {
        if (loader == null) return teams;
        RosterTemplatesParams value = cached;
        if (value == null) synchronized (this) { if (cached == null) cached = loader.get(); value = cached; }
        return value.teams;
    }
    public static RosterTemplatesParams lazy(Path file) {
        return new RosterTemplatesParams(() -> {
            try { return fromJson(new com.fasterxml.jackson.databind.ObjectMapper().readTree(file.toFile())); }
            catch (java.io.IOException e) { throw new ParamsException("failed to read " + file + ": " + e.getMessage(), e); }
        });
    }

    public record RosterSlot(
            String playerId, String name, String position, int age,
            String tierProxy, Double tierRankPercentile, String productionSeason, Integer gamesPlayed,
            boolean likelyUndervalued,
            String archetypeDominant, double archetypeDominantWeight,
            String archetypeSecondary, double archetypeSecondaryWeight,
            Double capHitProxy) {}

    public static RosterTemplatesParams fromJson(JsonNode root) {
        JsonNode teamsNode = root.get("teams");
        if (teamsNode == null || !teamsNode.isObject() || teamsNode.size() != 32) {
            throw new ParamsException("roster_templates: 'teams' must be an object with 32 entries");
        }
        Map<String, List<RosterSlot>> result = new java.util.LinkedHashMap<>();
        java.util.Iterator<String> teamKeys = teamsNode.fieldNames();
        while (teamKeys.hasNext()) {
            String abbrev = teamKeys.next();
            List<RosterSlot> slots = new ArrayList<>();
            for (JsonNode p : teamsNode.get(abbrev)) {
                String playerId = textOrNull(p, "player_id");
                String name = p.get("name").asText();
                String position = p.get("position").asText();
                int age = p.get("age").asInt();
                if (name.isBlank() || position.isBlank() || age < 15 || age > 50) {
                    throw new ParamsException("roster_templates: malformed entry for " + abbrev);
                }

                JsonNode tierNode = p.get("quality_tier_proxy");
                String tierProxy = null;
                Double tierRankPercentile = null;
                String productionSeason = null;
                Integer gamesPlayed = null;
                boolean likelyUndervalued = false;
                if (tierNode != null && !tierNode.isNull()) {
                    tierProxy = textOrNull(tierNode, "tier_proxy");
                    tierRankPercentile = tierNode.hasNonNull("tier_rank_percentile")
                        ? tierNode.get("tier_rank_percentile").asDouble() : null;
                    productionSeason = textOrNull(tierNode, "production_season");
                    gamesPlayed = tierNode.hasNonNull("games_played") ? tierNode.get("games_played").asInt() : null;
                    likelyUndervalued = tierNode.path("likely_undervalued_role_player").asBoolean(false);
                }

                JsonNode archetypeNode = p.get("archetype_blend");
                String dominant = null;
                double dominantWeight = 0.0;
                String secondary = null;
                double secondaryWeight = 0.0;
                if (archetypeNode != null && !archetypeNode.isNull()) {
                    dominant = textOrNull(archetypeNode, "dominant");
                    dominantWeight = archetypeNode.path("dominant_weight").asDouble(0.0);
                    secondary = textOrNull(archetypeNode, "secondary");
                    secondaryWeight = archetypeNode.path("secondary_weight").asDouble(0.0);
                }

                Double capHitProxy = p.hasNonNull("cap_hit_proxy") ? p.get("cap_hit_proxy").asDouble() : null;

                slots.add(new RosterSlot(
                    playerId, name, position, age, tierProxy, tierRankPercentile, productionSeason, gamesPlayed,
                    likelyUndervalued, dominant, dominantWeight, secondary, secondaryWeight, capHitProxy));
            }
            if (slots.isEmpty()) {
                throw new ParamsException("roster_templates: team '" + abbrev + "' has no roster slots");
            }
            result.put(abbrev, List.copyOf(slots));
        }
        return new RosterTemplatesParams(Map.copyOf(result));
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return (v == null || v.isNull()) ? null : v.asText();
    }
}
