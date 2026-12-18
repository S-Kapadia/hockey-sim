package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ProspectPoolsParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        var root = new ObjectMapper().readTree(
            Path.of(System.getProperty("paramsDir"), "fitted/prospect_pools_2026-27.json").toFile());

        ProspectPoolsParams params = ProspectPoolsParams.fromJson(root);

        assertEquals(32, params.teams().size());
        assertEquals(30, params.teams().get("ANA").size());
        assertTrue(params.teams().values().stream().allMatch(list -> list.size() <= 30));
    }
}
