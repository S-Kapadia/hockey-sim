package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.JerseyNumbersParams;
import java.nio.file.Path;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class JerseyNumberAssignerTest {

    private static JerseyNumbersParams loadParams() throws Exception {
        return JerseyNumbersParams.fromToml(
            Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/jersey_numbers.toml")));
    }

    @Test
    void everySampledNumberIsInRange() throws Exception {
        JerseyNumbersParams params = loadParams();
        RandomGenerator rng = new java.util.SplittableRandom(41L);

        for (int i = 0; i < 1000; i++) {
            int number = JerseyNumberAssigner.sample(rng, params);
            assertTrue(number >= 1 && number <= 99, "number " + number + " out of range [1,99]");
        }
    }

    @Test
    void popularNumbersAreOversampledRelativeToTheirShareOfTheFullRange() throws Exception {
        JerseyNumbersParams params = loadParams();
        RandomGenerator rng = new java.util.SplittableRandom(43L);

        int n = 5000;
        int popularHits = 0;
        for (int i = 0; i < n; i++) {
            int number = JerseyNumberAssigner.sample(rng, params);
            if (params.popularNumbers().contains(number)) {
                popularHits++;
            }
        }
        double observed = popularHits / (double) n;

        // Expected: popularProbability draws always land in the popular set,
        // plus (1 - popularProbability) draws from the full 1-98 range that
        // happen to land in the popular set by chance.
        double expected = params.popularProbability()
            + (1 - params.popularProbability()) * (params.popularNumbers().size() / 98.0);

        assertTrue(Math.abs(observed - expected) < 0.05,
            "observed popular-number rate " + observed + " should be close to expected " + expected);
    }
}
