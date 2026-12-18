package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.DraftValueProxyParams;
import java.nio.file.Path;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class DraftInfoGeneratorTest {

    private final DraftValueProxyParams params = DraftValueProxyParams.fromToml(parseToml());

    private static org.tomlj.TomlParseResult parseToml() {
        try {
            return Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/draft_value_proxy.toml"));
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void generationalTiersAreNeverUdfa() {
        RandomGenerator rng = new java.util.SplittableRandom(59L);
        for (int i = 0; i < 50; i++) {
            var info = DraftInfoGenerator.sample(28, 2026, "generational", 2026, false, rng, params);
            assertTrue(!info.udfa());
            assertNotNull(info.draftYear());
        }
    }

    @Test
    void udfaEntriesHaveNoRoundOrPick() {
        RandomGenerator rng = new java.util.SplittableRandom(61L);
        boolean sawUdfa = false;
        for (int i = 0; i < 200; i++) {
            var info = DraftInfoGenerator.sample(24, 2026, "ahl_and_junior", 2026, false, rng, params);
            if (info.udfa()) {
                sawUdfa = true;
                assertNull(info.round());
                assertNull(info.overallPick());
            }
        }
        assertTrue(sawUdfa);
    }
}
