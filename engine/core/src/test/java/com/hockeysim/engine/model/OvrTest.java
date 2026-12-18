package com.hockeysim.engine.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.OvrWeightsParams;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class OvrTest {

    @Test
    void isMonotonicInEveryComposite() throws Exception {
        OvrWeightsParams weights = OvrWeightsParams.fromToml(
            Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/ovr_weights.toml")));

        SkaterComposites low = new SkaterComposites(40, 40, 40, 40, 40, 40, 40, 40);
        SkaterComposites high = new SkaterComposites(80, 80, 80, 80, 80, 80, 80, 80);

        assertTrue(Ovr.forSkater(Position.C, high, weights) > Ovr.forSkater(Position.C, low, weights));
    }

    @Test
    void isClampedToZeroToOneHundred() throws Exception {
        OvrWeightsParams weights = OvrWeightsParams.fromToml(
            Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/ovr_weights.toml")));

        SkaterComposites maxed = new SkaterComposites(100, 100, 100, 100, 100, 100, 100, 100);

        assertEquals(100, Ovr.forSkater(Position.D, maxed, weights));
    }

    @Test
    void weightsDifferByPosition() throws Exception {
        OvrWeightsParams weights = OvrWeightsParams.fromToml(
            Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/ovr_weights.toml")));

        // possession-heavy, suppression-light composite -- C should rate it higher than D
        SkaterComposites profile = new SkaterComposites(50, 50, 50, 50, 40, 40, 50, 90);

        int ovrAtCenter = Ovr.forSkater(Position.C, profile, weights);
        int ovrAtD = Ovr.forSkater(Position.D, profile, weights);

        assertTrue(ovrAtCenter > ovrAtD);
    }

    @Test
    void goalieOvrIsMonotonic() throws Exception {
        OvrWeightsParams weights = OvrWeightsParams.fromToml(
            Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/ovr_weights.toml")));

        GoalieComposites low = new GoalieComposites(40, 40, 40, 40, 40, 40, 40);
        GoalieComposites high = new GoalieComposites(80, 80, 80, 80, 80, 80, 80);

        assertTrue(Ovr.forGoalie(high, weights) > Ovr.forGoalie(low, weights));
    }
}
