package com.hockeysim.engine.params;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

public record ConferenceDivisionsParams(List<TeamAlignment> teams) {

    public record TeamAlignment(String abbrev, String conference, String division) {}

    public static ConferenceDivisionsParams fromJson(JsonNode root) {
        JsonNode checks = root.get("checks");
        if (checks == null || !checks.path("all_pass").asBoolean(false)) {
            throw new ParamsException("conference_divisions: source file reports checks did not all pass");
        }
        JsonNode teamsNode = root.get("teams");
        if (teamsNode == null || !teamsNode.isArray() || teamsNode.size() != 32) {
            throw new ParamsException("conference_divisions: 'teams' must be a 32-element array");
        }
        List<TeamAlignment> teams = new ArrayList<>();
        for (JsonNode t : teamsNode) {
            String abbrev = t.get("team").asText();
            String conference = t.get("conference").asText();
            String division = t.get("division").asText();
            if (abbrev.isBlank() || conference.isBlank() || division.isBlank()) {
                throw new ParamsException("conference_divisions: a team entry is missing a field");
            }
            teams.add(new TeamAlignment(abbrev, conference, division));
        }
        return new ConferenceDivisionsParams(List.copyOf(teams));
    }
}
