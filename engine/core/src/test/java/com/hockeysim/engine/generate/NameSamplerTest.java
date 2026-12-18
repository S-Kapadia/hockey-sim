package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hockeysim.engine.params.DemographicsParams;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class NameSamplerTest {

    @Test
    void samplesOnlyFromThePopulationsNamePool() throws Exception {
        var root = new ObjectMapper().readTree(
            Path.of(System.getProperty("paramsDir"), "fitted/demographics.json").toFile());
        DemographicsParams params = DemographicsParams.fromJson(root);
        RandomGenerator rng = new java.util.SplittableRandom(5L);

        Set<String> validFirstNames = new HashSet<>();
        params.namesAndBirthplacesByCountry().get("CAN").firstNames()
            .forEach(n -> validFirstNames.add(n.name()));

        Set<String> validLastNames = new HashSet<>();
        params.namesAndBirthplacesByCountry().get("CAN").lastNames()
            .forEach(n -> validLastNames.add(n.name()));

        for (int i = 0; i < 50; i++) {
            var name = NameSampler.sample("CAN", rng, params);
            assertTrue(validFirstNames.contains(name.firstName()));
            assertTrue(validLastNames.contains(name.lastName()));
        }
    }
}
