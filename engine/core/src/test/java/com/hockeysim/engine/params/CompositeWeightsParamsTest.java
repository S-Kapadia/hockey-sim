package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class CompositeWeightsParamsTest {

    @Test
    void loadsTheRealFileAndWeightsSumToOne() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/composite_weights.toml"));
        CompositeWeightsParams params = CompositeWeightsParams.fromToml(toml);

        double sum = params.weights("skater.transition").values().stream().mapToDouble(Double::doubleValue).sum();
        assertEquals(1.0, sum, 1e-9);
    }

    @Test
    void rejectsWeightsThatDoNotSumToOne() {
        TomlParseResult toml = Toml.parse("[skater.transition]\ntop_speed = 0.5\n");
        assertThrows(ParamsException.class, () -> CompositeWeightsParams.fromToml(toml));
    }

    @Test
    void rejectsCompositeEntryThatIsNotATable() {
        TomlParseResult toml = Toml.parse("[skater]\ntransition = 5\n");
        assertThrows(ParamsException.class, () -> CompositeWeightsParams.fromToml(toml));
    }
}
