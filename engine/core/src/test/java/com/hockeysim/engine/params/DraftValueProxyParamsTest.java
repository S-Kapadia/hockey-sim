package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class DraftValueProxyParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/draft_value_proxy.toml"));
        DraftValueProxyParams params = DraftValueProxyParams.fromToml(toml);

        assertEquals(9, params.skaterTiers().size());
        assertEquals(9, params.goalieTiers().size());
        assertEquals(1, params.skaterTier("generational").minRound());
        assertEquals(1, params.skaterTier("generational").maxRound());
        assertEquals(0.0, params.skaterTier("generational").udfaProbability());
        assertEquals(0.75, params.goalieTier("ahl_and_junior_depth").udfaProbability());
    }

    @Test
    void rejectsInvalidRoundRange() {
        TomlParseResult toml = Toml.parse("[tier.invalid]\nmin_round = 5\nmax_round = 2\nudfa_probability = 0.5\n");
        assertThrows(ParamsException.class, () -> DraftValueProxyParams.fromToml(toml));
    }

    @Test
    void rejectsANonNumericUdfaProbability() {
        TomlParseResult toml = Toml.parse("[tier.invalid]\nmin_round = 1\nmax_round = 2\nudfa_probability = \"invalid\"\n");
        assertThrows(ParamsException.class, () -> DraftValueProxyParams.fromToml(toml));
    }
}
