package com.hockeysim.engine.model;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.CompositeWeightsParams;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class GoalieCompositesTest {

    @Test
    void higherInputRatingsNeverLowerTheComposite() throws Exception {
        CompositeWeightsParams weights = CompositeWeightsParams.fromToml(
            Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/composite_weights.toml")));

        GoalieRatings low = flat(40);
        GoalieRatings high = flat(80);

        GoalieComposites lowComposites = GoalieComposites.from(low, 190, 50, weights);
        GoalieComposites highComposites = GoalieComposites.from(high, 190, 50, weights);

        assertTrue(highComposites.highDangerSaving() > lowComposites.highDangerSaving());
    }

    private GoalieRatings flat(int v) {
        return new GoalieRatings(v, v, v, v, v, v, v, v, v, v, v, v, v, v);
    }
}
