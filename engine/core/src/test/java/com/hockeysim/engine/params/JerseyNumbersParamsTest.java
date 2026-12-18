package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class JerseyNumbersParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/jersey_numbers.toml"));
        JerseyNumbersParams params = JerseyNumbersParams.fromToml(toml);

        assertEquals(30, params.popularNumbers().size());
        assertEquals(0.4, params.popularProbability());
        assertEquals(99, params.popularNumbers().get(params.popularNumbers().size() - 1));
    }

    @Test
    void rejectsAnInvalidProbability() {
        TomlParseResult toml = Toml.parse("popular_numbers = [1, 2, 3]\npopular_probability = 1.5\n");
        assertThrows(ParamsException.class, () -> JerseyNumbersParams.fromToml(toml));
    }
}
