package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hockeysim.engine.params.DemographicsParams;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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

    @Test
    void canadianGivenNameAndSurnameComeFromOneLocaleSet() throws Exception {
        var en = new DemographicsParams.NameSet(70,
            List.of(new DemographicsParams.WeightedName("EnglishFirst", 1)),
            List.of(new DemographicsParams.WeightedName("EnglishLast", 1)));
        var fr = new DemographicsParams.NameSet(30,
            List.of(new DemographicsParams.WeightedName("FrenchFirst", 1)),
            List.of(new DemographicsParams.WeightedName("FrenchLast", 1)));
        var canada = new DemographicsParams.CountryNames(List.of(), List.of(),
            List.of(new DemographicsParams.Birthplace("Testville", "TT", 1)), List.of(en, fr));
        var params = new DemographicsParams(Map.of("CAN", 1.0), Map.of(), Map.of(), Map.of(), Map.of(), 0.5,
            Map.of("CAN", canada));
        RandomGenerator rng = new java.util.SplittableRandom(700L);
        int frenchLocaleSamples = 0;
        for (int i = 0; i < 1000; i++) {
            var name = NameSampler.sample("CAN", rng, params);
            String fullName = name.firstName() + " " + name.lastName();
            assertTrue(fullName.equals("EnglishFirst EnglishLast") || fullName.equals("FrenchFirst FrenchLast"));
            if (fullName.startsWith("French")) frenchLocaleSamples++;
        }
        assertTrue(frenchLocaleSamples >= 200 && frenchLocaleSamples <= 400,
            "expected roughly 30% fr_CA names, got " + frenchLocaleSamples);
    }

    @Test
    void sampleExcludingNeverReturnsAnExcludedFullNameWhenAnAlternativeExists() {
        // Tiny country: 2 first names x 1 last name = exactly 2 possible
        // full-name combinations. Exclude one of the two -- sampleExcluding
        // must always return the other.
        DemographicsParams params = tinyCountryParams(
            List.of(new DemographicsParams.WeightedName("Alpha", 1), new DemographicsParams.WeightedName("Beta", 1)),
            List.of(new DemographicsParams.WeightedName("Gamma", 1)));
        RandomGenerator rng = new java.util.SplittableRandom(7L);
        Set<String> excluded = Set.of("alpha gamma");

        for (int i = 0; i < 50; i++) {
            var name = NameSampler.sampleExcluding("TINY", rng, params, excluded);
            assertEquals("Beta", name.firstName());
            assertEquals("Gamma", name.lastName());
        }
    }

    @Test
    void sampleExcludingRejectsIdenticalFirstAndLastNames() {
        DemographicsParams params = tinyCountryParams(
            List.of(new DemographicsParams.WeightedName("Alpha", 1),
                new DemographicsParams.WeightedName("Beta", 1)),
            List.of(new DemographicsParams.WeightedName("Alpha", 1)));
        var name = NameSampler.sampleExcluding("TINY", new java.util.SplittableRandom(19L), params, Set.of());
        assertEquals("Beta", name.firstName());
        assertEquals("Alpha", name.lastName());
    }

    @Test
    void sampleExcludingThrowsWhenEveryPossibleCombinationIsExcluded() {
        // 1 first name x 1 last name = exactly 1 possible combination, and
        // that combination is excluded -- sampleExcluding has nothing valid
        // to return and must fail fast after exhausting its attempt budget,
        // rather than looping forever undetected.
        DemographicsParams params = tinyCountryParams(
            List.of(new DemographicsParams.WeightedName("Alpha", 1)),
            List.of(new DemographicsParams.WeightedName("Gamma", 1)));
        RandomGenerator rng = new java.util.SplittableRandom(11L);
        Set<String> excluded = Set.of("alpha gamma");

        assertThrows(IllegalStateException.class,
            () -> NameSampler.sampleExcluding("TINY", rng, params, excluded));
    }

    private static DemographicsParams tinyCountryParams(
            List<DemographicsParams.WeightedName> firstNames, List<DemographicsParams.WeightedName> lastNames) {
        var birthplaces = List.of(new DemographicsParams.Birthplace("Testville", "TT", 1));
        var countries = Map.of("TINY", new DemographicsParams.CountryNames(firstNames, lastNames, birthplaces));
        return new DemographicsParams(
            Map.of("TINY", 1.0), Map.of(), Map.of(), Map.of(), Map.of(), 0.5, countries);
    }
}
