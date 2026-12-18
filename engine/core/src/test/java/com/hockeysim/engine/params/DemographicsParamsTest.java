package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class DemographicsParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        var root = new ObjectMapper().readTree(
            Path.of(System.getProperty("paramsDir"), "fitted/demographics.json").toFile());

        DemographicsParams params = DemographicsParams.fromJson(root);

        assertEquals(0.29055, params.nationalityShare().get("USA"), 1e-5);
        assertTrue(params.namesAndBirthplacesByCountry().containsKey("USA"));
        assertEquals(28, params.namesAndBirthplacesByCountry().size());
        assertEquals(12, params.birthMonthShare().size());
    }

    @Test
    void rejectsAShareOutsideZeroToOne() {
        var mapper = new ObjectMapper();
        var root = mapper.createObjectNode();
        var share = mapper.createObjectNode();
        var usa = mapper.createObjectNode();
        usa.put("central", 1.5);
        share.set("USA", usa);
        root.set("nationality_share", share);

        assertThrows(ParamsException.class, () -> DemographicsParams.fromJson(root));
    }
}
