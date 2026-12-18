package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class RosterTemplatesParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        var root = new ObjectMapper().readTree(
            Path.of(System.getProperty("paramsDir"), "fitted/roster_templates_2026-27.json").toFile());

        RosterTemplatesParams params = RosterTemplatesParams.fromJson(root);

        assertEquals(32, params.teams().size());
        assertEquals(24, params.teams().get("ANA").size());
        assertTrue(params.teams().get("ANA").stream().anyMatch(s -> s.name().equals("Leo Carlsson")));
    }
}
