package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class InjuryDurationParamsTest {
    @Test
    void authoredPlaceholderUsesTheRequestedFatTailedBandsAndStableSampling() {
        InjuryDurationParams params = ParamsLoader.load(Path.of(System.getProperty("paramsDir"))).injuryDuration();
        assertTrue(params.placeholder());
        assertTrue(params.sourceNote().contains("D2"));
        assertEquals(List.of(
            new InjuryDurationParams.DurationBand(0.50, 1, 6),
            new InjuryDurationParams.DurationBand(0.35, 7, 21),
            new InjuryDurationParams.DurationBand(0.12, 22, 60),
            new InjuryDurationParams.DurationBand(0.03, 61, 180)), params.bands());

        var a = new SplittableRandom(4501);
        var b = new SplittableRandom(4501);
        for (int i = 0; i < 500; i++) assertEquals(params.sampleDays(a), params.sampleDays(b));
    }
}
