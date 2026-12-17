package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class OvrWeightsParamsTest {

    @Test
    void loadsTheRealFileAndWeightsSumToOne() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/ovr_weights.toml"));
        OvrWeightsParams params = OvrWeightsParams.fromToml(toml);

        double sum = params.weights("skater.D").values().stream().mapToDouble(Double::doubleValue).sum();
        assertEquals(1.0, sum, 1e-9);
    }

    @Test
    void rejectsWeightsThatDoNotSumToOne() {
        TomlParseResult toml = Toml.parse("[goalie.G]\nhigh_danger_saving = 0.9\n");
        assertThrows(ParamsException.class, () -> OvrWeightsParams.fromToml(toml));
    }

    @Test
    void rejectsPositionEntryThatIsNotATable() {
        TomlParseResult toml = Toml.parse("[skater]\nD = 5\n");
        assertThrows(ParamsException.class, () -> OvrWeightsParams.fromToml(toml));
    }
}
