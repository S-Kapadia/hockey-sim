package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class SizeSpreadParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/size_spread.toml"));
        SizeSpreadParams params = SizeSpreadParams.fromToml(toml);

        assertEquals(6.0, params.heightCmSd());
        assertEquals(8.0, params.weightKgSd());
    }

    @Test
    void rejectsANonPositiveSd() {
        TomlParseResult toml = Toml.parse("height_cm_sd = 0\nweight_kg_sd = 8.0\n");
        assertThrows(ParamsException.class, () -> SizeSpreadParams.fromToml(toml));
    }

    @Test
    void rejectsANonNumericHeightSd() {
        TomlParseResult toml = Toml.parse("height_cm_sd = \"six\"\nweight_kg_sd = 8.0\n");
        assertThrows(ParamsException.class, () -> SizeSpreadParams.fromToml(toml));
    }
}
