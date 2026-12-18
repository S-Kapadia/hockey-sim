package com.hockeysim.engine.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.CompositeWeightsParams;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class SkaterCompositesTest {

    @Test
    void higherInputRatingsNeverLowerTheComposite() throws Exception {
        CompositeWeightsParams weights = CompositeWeightsParams.fromToml(
            Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/composite_weights.toml")));

        SkaterRatings low = flat(40);
        SkaterRatings high = flat(80);

        SkaterComposites lowComposites = SkaterComposites.from(low, weights);
        SkaterComposites highComposites = SkaterComposites.from(high, weights);

        assertTrue(highComposites.transition() > lowComposites.transition());
        assertTrue(highComposites.finishing() > lowComposites.finishing());
    }

    @Test
    void isClampedToZeroToOneHundred() throws Exception {
        CompositeWeightsParams weights = CompositeWeightsParams.fromToml(
            Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/composite_weights.toml")));

        SkaterComposites composites = SkaterComposites.from(flat(100), weights);

        assertEquals(100, composites.transition());
        assertEquals(100, composites.possession());
    }

    private SkaterRatings flat(int v) {
        return new SkaterRatings(v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v);
    }
}
