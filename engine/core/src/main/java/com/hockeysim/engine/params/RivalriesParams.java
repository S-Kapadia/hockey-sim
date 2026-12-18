package com.hockeysim.engine.params;

import java.util.List;
import java.util.Set;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

public record RivalriesParams(List<Rivalry> rivalries) {

    public record Rivalry(String teamA, String teamB, int strength, String label) {}

    // Decision 22: validated against the real 2026-27 abbreviations rather than
    // a hardcoded list, so this fails fast on a typo or a franchise that
    // doesn't exist -- validAbbrevs comes from ConferenceDivisionsParams,
    // loaded first by ParamsLoader (Task A6).
    public static RivalriesParams fromToml(TomlParseResult toml, Set<String> validAbbrevs) {
        TomlArray array = toml.getArray("rivalry");
        if (array == null) {
            throw new ParamsException("rivalries: missing array 'rivalry'");
        }
        List<Rivalry> rivalries = new java.util.ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            TomlTable r = array.getTable(i);
            String a = r.getString("team_a");
            String b = r.getString("team_b");
            Long strength = r.getLong("strength");
            String label = r.getString("label");
            if (a == null || b == null || strength == null || strength < 0 || strength > 100 || label == null) {
                throw new ParamsException("rivalries: rivalry[" + i + "] malformed");
            }
            if (!validAbbrevs.contains(a)) {
                throw new ParamsException("rivalries: rivalry[" + i + "].team_a '" + a + "' is not a real team abbreviation");
            }
            if (!validAbbrevs.contains(b)) {
                throw new ParamsException("rivalries: rivalry[" + i + "].team_b '" + b + "' is not a real team abbreviation");
            }
            rivalries.add(new Rivalry(a, b, strength.intValue(), label));
        }
        return new RivalriesParams(List.copyOf(rivalries));
    }
}
