package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.params.DemographicsParams;
import com.hockeysim.engine.params.SizeSpreadParams;
import java.nio.file.Path;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class SizeSamplerTest {

    private static DemographicsParams loadDemographics() throws Exception {
        var root = new ObjectMapper().readTree(
            Path.of(System.getProperty("paramsDir"), "fitted/demographics.json").toFile());
        return DemographicsParams.fromJson(root);
    }

    private static SizeSpreadParams loadSpread() throws Exception {
        return SizeSpreadParams.fromToml(
            Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/size_spread.toml")));
    }

    @Test
    void heightIsCenteredOnTheDemographicMeanWithSpread() throws Exception {
        DemographicsParams demographics = loadDemographics();
        SizeSpreadParams spread = loadSpread();
        RandomGenerator rng = new java.util.SplittableRandom(11L);

        int n = 500;
        double sum = 0;
        for (int i = 0; i < n; i++) {
            sum += SizeSampler.sample(Position.D, rng, demographics, spread).heightCm();
        }
        double mean = sum / n;

        assertTrue(Math.abs(mean - demographics.heightCmByPosition().get("D")) < 1.5);
    }

    @Test
    void heightAndWeightAreCorrelated() throws Exception {
        DemographicsParams demographics = loadDemographics();
        SizeSpreadParams spread = loadSpread();
        RandomGenerator rng = new java.util.SplittableRandom(59L);

        int n = 500;
        double meanHeightForTallSample = 0;
        double meanWeightForTallSample = 0;
        double meanHeightForShortSample = 0;
        double meanWeightForShortSample = 0;
        int tallCount = 0;
        int shortCount = 0;
        for (int i = 0; i < n; i++) {
            var size = SizeSampler.sample(Position.D, rng, demographics, spread);
            if (size.heightZScore() > 0.5) {
                meanHeightForTallSample += size.heightCm(); meanWeightForTallSample += size.weightKg(); tallCount++;
            } else if (size.heightZScore() < -0.5) {
                meanHeightForShortSample += size.heightCm(); meanWeightForShortSample += size.weightKg(); shortCount++;
            }
        }

        assertTrue((meanWeightForTallSample / tallCount) > (meanWeightForShortSample / shortCount),
            "taller players should average heavier given rho=0.6");
    }
}
