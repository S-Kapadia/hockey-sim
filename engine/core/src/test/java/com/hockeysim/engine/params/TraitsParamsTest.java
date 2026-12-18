package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class TraitsParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/traits.toml"));
        TraitsParams params = TraitsParams.fromToml(toml);

        assertEquals(60.0, params.distribution("temperament").mean());
        assertEquals(6.0, params.distribution("clutch").sd());
        assertEquals(1, params.correlations().stream().filter(c -> c.a().equals("leadership")
            && c.b().equals("work_ethic")).count());
        assertEquals(0.25, params.correlations().stream().filter(c -> c.a().equals("leadership")
            && c.b().equals("temperament")).findFirst().orElseThrow().rho());
        assertEquals(-0.25, params.ratingCorrelations().stream().filter(c -> c.trait().equals("temperament")
            && c.rating().equals("fighting")).findFirst().orElseThrow().rho());
        assertEquals(3, params.ratingCorrelations().stream().filter(c -> c.trait().equals("adaptability")).count());
        assertEquals(-0.25, params.tendencyCorrelations().stream().filter(c -> c.trait().equals("temperament")
            && c.tendency().equals("physical_play")).findFirst().orElseThrow().rho());
        assertEquals(-10, params.archetypeTilts().stream()
            .filter(t -> t.archetypeLabel().equals("Agitator") && t.trait().equals("temperament"))
            .findFirst().orElseThrow().delta());
    }

    @Test
    void rejectsANegativeSd() {
        TomlParseResult toml = Toml.parse("[trait.clutch]\nmean = 50\nsd = -1\n");
        assertThrows(ParamsException.class, () -> TraitsParams.fromToml(toml));
    }

    @Test
    void rejectsATraitRatingCorrelationWithAnUnknownTrait() {
        TomlParseResult toml = Toml.parse(
            "[trait.clutch]\nmean = 50\nsd = 6\n"
                + "[[trait_rating_correlation]]\ntrait = \"not_a_trait\"\nrating = \"fighting\"\nrho = 0.2\n");
        assertThrows(ParamsException.class, () -> TraitsParams.fromToml(toml));
    }

    @Test
    void rejectsANonNumericMean() {
        TomlParseResult toml = Toml.parse("[trait.clutch]\nmean = \"fifty\"\nsd = 6\n");
        assertThrows(ParamsException.class, () -> TraitsParams.fromToml(toml));
    }
}
