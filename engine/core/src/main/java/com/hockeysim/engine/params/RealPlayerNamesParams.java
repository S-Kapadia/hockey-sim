package com.hockeysim.engine.params;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Full names from every player biography in the fitted Reality DB export. */
public record RealPlayerNamesParams(Set<String> fullNamesLowercase) {
    public static RealPlayerNamesParams fromJson(JsonNode root) {
        JsonNode names = root.get("full_names");
        if (names == null || !names.isArray()) {
            throw new ParamsException("real_player_names: missing full_names array");
        }
        Set<String> result = new LinkedHashSet<>();
        for (JsonNode name : names) {
            if (!name.isTextual() || name.asText().isBlank()) {
                throw new ParamsException("real_player_names: full_names entries must be non-empty strings");
            }
            result.add(normalize(name.asText()));
        }
        return new RealPlayerNamesParams(Collections.unmodifiableSet(result));
    }

    public static String normalize(String name) {
        return String.join(" ", name.strip().split("\\s+")).toLowerCase(Locale.ROOT);
    }
}
