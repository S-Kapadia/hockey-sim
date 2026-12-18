package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ConferenceDivisionsParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        var root = new ObjectMapper().readTree(
            Path.of(System.getProperty("paramsDir"), "fitted/conference_divisions_2026-27.json").toFile());

        ConferenceDivisionsParams params = ConferenceDivisionsParams.fromJson(root);

        assertEquals(32, params.teams().size());
        assertEquals(1, params.teams().stream().filter(t -> t.abbrev().equals("TOR")
            && t.division().equals("Atlantic")).count());
    }
}
