package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.Archetype;
import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.params.TendencyTiltsParams;
import com.hockeysim.engine.params.TraitsParams;
import java.nio.file.Path;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class TendenciesSamplerTest {

    private final TendencyTiltsParams tendencyTilts = TendencyTiltsParams.fromToml(
        parseToml("authored/tendency_tilts.toml"));
    private final TraitsParams traitsParams = TraitsParams.fromToml(
        parseToml("authored/traits.toml"));

    private static org.tomlj.TomlParseResult parseToml(String relativePath) {
        try {
            return Toml.parse(Path.of(System.getProperty("paramsDir"), relativePath));
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void snipersLeanTowardShootingOverPassingOnAverage() {
        RandomGenerator rng = new java.util.SplittableRandom(13L);
        int n = 200;
        double sum = 0;
        for (int i = 0; i < n; i++) {
            sum += TendenciesSampler.forSkater(
                Position.RW, Archetype.SNIPER, 60, rng, tendencyTilts, traitsParams).shootVsPass();
        }
        assertTrue(sum / n > 0.55);
    }

    @Test
    void forwardsGetANeutralActivationValue() {
        RandomGenerator rng = new java.util.SplittableRandom(17L);
        var tendencies = TendenciesSampler.forSkater(
            Position.C, Archetype.CEREBRAL_PLAYMAKER, 60, rng, tendencyTilts, traitsParams);
        assertTrue(tendencies.activation() == 0.5);
    }

    @Test
    void valuesStayInZeroToOne() {
        RandomGenerator rng = new java.util.SplittableRandom(19L);
        for (int i = 0; i < 100; i++) {
            var t = TendenciesSampler.forSkater(
                Position.D, Archetype.OFFENSIVE_ROVER, 60, rng, tendencyTilts, traitsParams);
            assertTrue(t.activation() >= 0.0 && t.activation() <= 1.0);
        }
    }

    @Test
    void hotTemperedPlayersLeanMorePhysicalThanCalmOnesOfTheSameArchetype() {
        RandomGenerator rng = new java.util.SplittableRandom(23L);
        int n = 300;
        double calmSum = 0;
        double hotSum = 0;
        for (int i = 0; i < n; i++) {
            calmSum += TendenciesSampler.forSkater(
                Position.C, Archetype.CEREBRAL_PLAYMAKER, 90, rng, tendencyTilts, traitsParams).physicalPlay();
            hotSum += TendenciesSampler.forSkater(
                Position.C, Archetype.CEREBRAL_PLAYMAKER, 20, rng, tendencyTilts, traitsParams).physicalPlay();
        }
        assertTrue(hotSum / n > calmSum / n,
            "hot-tempered (low temperament value) players should lean more physical on average");
    }
}
