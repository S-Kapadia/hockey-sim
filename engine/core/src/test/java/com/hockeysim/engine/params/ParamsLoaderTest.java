package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ParamsLoaderTest {

    @Test
    void loadsTheRealParamsDirectoryEndToEnd() {
        Path paramsDir = Path.of(System.getProperty("paramsDir"));

        Params params = ParamsLoader.load(paramsDir);

        assertEquals(32, params.leagueRules().numTeams());
        assertTrue(params.baseRates().shotAttemptsPer60().containsKey("5v4/tied"));
        assertEquals("0.1.0", params.version().version());
        assertEquals(64, params.version().sha256Hash().length());
    }

    @Test
    void loadingTwiceProducesTheSameHash() {
        Path paramsDir = Path.of(System.getProperty("paramsDir"));

        Params first = ParamsLoader.load(paramsDir);
        Params second = ParamsLoader.load(paramsDir);

        assertEquals(first.version().sha256Hash(), second.version().sha256Hash());
    }
}
