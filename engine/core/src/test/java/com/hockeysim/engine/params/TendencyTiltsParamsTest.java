package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class TendencyTiltsParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/tendency_tilts.toml"));
        TendencyTiltsParams params = TendencyTiltsParams.fromToml(toml);

        assertTrue(params.tilts().stream().anyMatch(t -> t.archetypeLabel().equals("Sniper")
            && t.tendency().equals("shoot_vs_pass") && t.delta() == 0.2));
    }

    @Test
    void rejectsAnUnknownTendencyName() {
        TomlParseResult toml = Toml.parse(
            "[[tendency_tilt]]\narchetype = \"Sniper\"\ntendency = \"not_a_tendency\"\ndelta = 0.2\n");
        assertThrows(ParamsException.class, () -> TendencyTiltsParams.fromToml(toml));
    }
}
