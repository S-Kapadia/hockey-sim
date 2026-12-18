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
}
