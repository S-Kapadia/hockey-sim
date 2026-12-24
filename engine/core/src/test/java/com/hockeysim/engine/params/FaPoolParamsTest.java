package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class FaPoolParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/fa_pool.toml"));
        FaPoolParams params = FaPoolParams.fromToml(toml);

        assertEquals(1600, params.skaterCount());
        assertEquals(40, params.goalieCount());
        assertEquals(20, params.minAge());
        assertEquals(35, params.maxAge());
        assertEquals(5, params.skaterTierWeight().size());
        assertEquals(4, params.goalieTierWeight().size());
    }

    @Test
    void rejectsInvalidAgeRange() {
        TomlParseResult toml = Toml.parse(
            "skater_count = 100\ngoalie_count = 20\nmin_age = 35\nmax_age = 20\n"
                + "[skater_tier_weight]\nmiddle_six = 1.0\n"
                + "[goalie_tier_weight]\nquality_backup = 1.0\n");
        assertThrows(ParamsException.class, () -> FaPoolParams.fromToml(toml));
    }

    @Test
    void rejectsANonNumericSkaterTierWeight() {
        TomlParseResult toml = Toml.parse(
            "skater_count = 100\ngoalie_count = 20\nmin_age = 20\nmax_age = 35\n"
                + "[skater_tier_weight]\nmiddle_six = \"invalid\"\n"
                + "[goalie_tier_weight]\nquality_backup = 1.0\n");
        assertThrows(ParamsException.class, () -> FaPoolParams.fromToml(toml));
    }
}
