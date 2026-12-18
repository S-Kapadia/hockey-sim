package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hockeysim.engine.params.DemographicsParams;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class BirthplaceSamplerTest {

    @Test
    void samplesOnlyFromThePopulationsBirthplacePool() throws Exception {
        var root = new ObjectMapper().readTree(
            Path.of(System.getProperty("paramsDir"), "fitted/demographics.json").toFile());
        DemographicsParams params = DemographicsParams.fromJson(root);
        RandomGenerator rng = new java.util.SplittableRandom(17L);

        Set<String> validCities = new HashSet<>();
        params.namesAndBirthplacesByCountry().get("CAN").birthplaces()
            .forEach(b -> validCities.add(b.city()));

        for (int i = 0; i < 50; i++) {
            var place = BirthplaceSampler.sample("CAN", rng, params);
            assertTrue(validCities.contains(place.city()));
        }
    }
}
