package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class ArchetypeSharesParamsTest {

    @Test
    void loadsTheRealFileAndEachPositionSumsToOneHundred() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/archetype_shares.toml"));
        ArchetypeSharesParams params = ArchetypeSharesParams.fromToml(toml);

        assertEquals(8.0, params.shares("C").get("Dynamic Playmaker"));
        double sum = params.shares("D").values().stream().mapToDouble(Double::doubleValue).sum();
        assertEquals(100.0, sum, 0.5);
    }

    @Test
    void rejectsSharesThatDoNotSumToOneHundred() {
        TomlParseResult toml = Toml.parse("[C]\n\"Sniper\" = 50.0\n");
        assertThrows(ParamsException.class, () -> ArchetypeSharesParams.fromToml(toml));
    }

    @Test
    void rejectsWrongTypedPositionTable() {
        TomlParseResult toml = Toml.parse("C = 42\nLW = {}\nRW = {}\nD = {}\nG = {}");
        ParamsException ex = assertThrows(ParamsException.class, () -> ArchetypeSharesParams.fromToml(toml));
        assertEquals("archetype_shares: 'C' has the wrong type", ex.getMessage());
    }

    @Test
    void rejectsWrongTypedArchetypeShare() {
        TomlParseResult toml = Toml.parse("[C]\n\"Sniper\" = \"not a number\"\n\"Other\" = 50.0");
        ParamsException ex = assertThrows(ParamsException.class, () -> ArchetypeSharesParams.fromToml(toml));
        assertEquals("archetype_shares: 'C.Sniper' must be in [0, 100]", ex.getMessage());
    }
}
