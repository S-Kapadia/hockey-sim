package com.hockeysim.engine.params;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public record ProspectPoolsParams(Map<String, List<ProspectSlot>> teams) {

    public record ProspectSlot(
            String playerId, String firstName, String lastName, String position, String birthCountry,
            String birthDate, String source, Integer draftYear, Integer draftRound, Integer draftOverallPick,
            String amateurLeague) {}

    public static ProspectPoolsParams fromJson(JsonNode root) {
        Integer hardCap = root.hasNonNull("hard_cap") ? root.get("hard_cap").asInt() : null;
        if (hardCap == null || hardCap != 30) {
            throw new ParamsException("prospect_pools: expected hard_cap = 30, got " + hardCap);
        }
        JsonNode poolsNode = root.get("pools");
        if (poolsNode == null || !poolsNode.isObject() || poolsNode.size() != 32) {
            throw new ParamsException("prospect_pools: 'pools' must be an object with 32 entries");
        }
        Map<String, List<ProspectSlot>> result = new java.util.LinkedHashMap<>();
        java.util.Iterator<String> teamKeys = poolsNode.fieldNames();
        while (teamKeys.hasNext()) {
            String abbrev = teamKeys.next();
            List<ProspectSlot> slots = new ArrayList<>();
            for (JsonNode e : poolsNode.get(abbrev)) {
                String firstName = e.get("first_name").asText();
                String lastName = e.get("last_name").asText();
                String position = e.get("position").asText();
                String birthCountry = e.get("birth_country").asText();
                String source = e.get("source").asText();
                if (firstName.isBlank() || lastName.isBlank() || position.isBlank() || source.isBlank()) {
                    throw new ParamsException("prospect_pools: malformed entry for " + abbrev);
                }
                slots.add(new ProspectSlot(
                    textOrNull(e, "player_id"), firstName, lastName, position, birthCountry,
                    textOrNull(e, "birth_date"), source,
                    intOrNull(e, "draft_year"), intOrNull(e, "draft_round"), intOrNull(e, "draft_overall_pick"),
                    textOrNull(e, "amateur_league")));
            }
            if (slots.size() > 30) {
                throw new ParamsException("prospect_pools: team '" + abbrev + "' exceeds the 30-prospect hard cap");
            }
            result.put(abbrev, List.copyOf(slots));
        }
        return new ProspectPoolsParams(Map.copyOf(result));
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return (v == null || v.isNull()) ? null : v.asText();
    }

    private static Integer intOrNull(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return (v == null || v.isNull()) ? null : v.asInt();
    }
}
