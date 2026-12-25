package com.hockeysim.engine.params;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.nio.file.Path;
import java.util.function.Supplier;

/** Full names from every player biography in the fitted Reality DB export. */
public final class RealPlayerNamesParams {
    private final Supplier<Set<String>> loader;
    private volatile Set<String> cached;
    public RealPlayerNamesParams(Set<String> names) { this.cached = names; this.loader = () -> names; }
    private RealPlayerNamesParams(Supplier<Set<String>> loader) { this.loader = loader; }
    public static RealPlayerNamesParams lazy(Path file) {
        return new RealPlayerNamesParams(() -> {
            try { return fromJson(new ObjectMapper().readTree(file.toFile())).fullNamesLowercase(); }
            catch (java.io.IOException e) { throw new ParamsException("failed to read " + file + ": " + e.getMessage(), e); }
        });
    }
    public Set<String> fullNamesLowercase() {
        Set<String> value = cached;
        if (value == null) synchronized (this) { if (cached == null) cached = loader.get(); value = cached; }
        return value;
    }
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
