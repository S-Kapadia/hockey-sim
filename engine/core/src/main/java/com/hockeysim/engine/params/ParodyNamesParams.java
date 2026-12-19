package com.hockeysim.engine.params;

import java.util.Map;
import java.util.Set;
import org.tomlj.TomlParseResult;

public record ParodyNamesParams(Map<String, String> nameByAbbrev) {

    public String name(String abbrev) {
        String name = nameByAbbrev.get(abbrev);
        if (name == null) {
            throw new ParamsException("parody_names: no entry for '" + abbrev + "'");
        }
        return name;
    }

    public static ParodyNamesParams fromToml(TomlParseResult toml, Set<String> validAbbrevs) {
        Map<String, String> names = new java.util.LinkedHashMap<>();
        for (String key : toml.keySet()) {
            String name = toml.getString(key);
            if (name == null || name.isBlank()) {
                throw new ParamsException("parody_names: '" + key + "' must be a non-blank string");
            }
            if (!validAbbrevs.contains(key)) {
                throw new ParamsException("parody_names: '" + key + "' is not a real team abbreviation");
            }
            names.put(key, name);
        }
        if (names.size() != validAbbrevs.size()) {
            throw new ParamsException(
                "parody_names: expected " + validAbbrevs.size() + " entries, got " + names.size());
        }
        return new ParodyNamesParams(Map.copyOf(names));
    }
}
