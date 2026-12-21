package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FittedRateResolverTest {
    @Test
    void usesFittedValueAboveMinimumSampleWithoutWarning() {
        var warnings = new ArrayList<String>();
        double value = FittedRateResolver.resolve("attempts", "5v5/tied", Map.of(
            "5v5/tied", new BaseRatesParams.RateEntry(58.0, Optional.empty(), 200)), Map.of(), 100, 55.0,
            warnings::add);
        assertEquals(58.0, value);
        assertEquals(0, warnings.size());
    }

    @Test
    void fallsBackToParentAndLogsWarning() {
        var warnings = new ArrayList<String>();
        double value = FittedRateResolver.resolve("attempts", "3v3/leading", Map.of(
            "3v3/tied", new BaseRatesParams.RateEntry(54.9, Optional.empty(), 150)),
            Map.of("3v3/leading", "3v3/tied"), 100, 55.0, warnings::add);
        assertEquals(54.9, value);
        assertEquals(1, warnings.size());
    }

    @Test
    void lowSampleFallsBackToAuthoredDefaultAndMissingFallbackFails() {
        var warnings = new ArrayList<String>();
        double value = FittedRateResolver.resolve("attempts", "3v3/leading", Map.of(
            "3v3/leading", new BaseRatesParams.RateEntry(20.0, Optional.empty(), 5)), Map.of(), 100,
            55.0, warnings::add);
        assertEquals(55.0, value);
        assertEquals(1, warnings.size());
        assertThrows(ParamsException.class, () -> FittedRateResolver.resolve("attempts", "3v3/leading",
            Map.of(), Map.of(), 100, null, warnings::add));
    }
}
