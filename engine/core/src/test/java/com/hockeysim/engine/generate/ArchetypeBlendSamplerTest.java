package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.params.ArchetypeSharesParams;
import java.nio.file.Path;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class ArchetypeBlendSamplerTest {

    private final ArchetypeSharesParams params = ArchetypeSharesParams.fromToml(parseToml("authored/archetype_shares.toml"));

    private static org.tomlj.TomlParseResult parseToml(String relativePath) {
        try {
            return Toml.parse(Path.of(System.getProperty("paramsDir"), relativePath));
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void mostBlendsHaveAMeaningfulSecondary() {
        RandomGenerator rng = new java.util.SplittableRandom(43L);
        int withSecondary = 0;
        int n = 200;
        for (int i = 0; i < n; i++) {
            var blend = ArchetypeBlendSampler.sample(Position.C, rng, params);
            if (blend.secondary() != null && blend.secondaryWeight() >= 0.15) {
                withSecondary++;
            }
        }
        assertTrue(withSecondary > n * 0.5);
    }

    @Test
    void pureArchetypesAreRare() {
        RandomGenerator rng = new java.util.SplittableRandom(47L);
        int pure = 0;
        int n = 300;
        for (int i = 0; i < n; i++) {
            var blend = ArchetypeBlendSampler.sample(Position.D, rng, params);
            if (blend.dominantWeight() >= 1.0) {
                pure++;
            }
        }
        assertTrue(pure < n * 0.15);
    }

    @Test
    void secondaryIsNeverTheSameAsDominant() {
        RandomGenerator rng = new java.util.SplittableRandom(53L);
        for (int i = 0; i < 300; i++) {
            var blend = ArchetypeBlendSampler.sample(Position.G, rng, params);
            if (blend.secondary() != null) {
                org.junit.jupiter.api.Assertions.assertNotEquals(blend.dominant(), blend.secondary());
            }
        }
    }
}
