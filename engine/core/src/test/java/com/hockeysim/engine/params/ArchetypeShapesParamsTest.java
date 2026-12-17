package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class ArchetypeShapesParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/archetype_shapes.toml"));
        ArchetypeShapesParams params = ArchetypeShapesParams.fromToml(toml);

        assertEquals(18, params.delta("forward.sniper", "shoot"));
        assertEquals(-18, params.delta("forward.enforcer", "skate"));
        assertEquals(java.util.List.of("release", "wrist_shot_accuracy"), params.peakRatings("forward.sniper"));
        assertEquals(java.util.List.of(), params.peakRatings("defense.two_way_d"));
    }

    @Test
    void goalieShapesHaveNoSaveZonesDelta() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/archetype_shapes.toml"));
        ArchetypeShapesParams params = ArchetypeShapesParams.fromToml(toml);

        assertThrows(ParamsException.class, () -> params.delta("goalie.hybrid", "save_zones"));
    }

    @Test
    void rejectsAnOutOfRangeDelta() {
        TomlParseResult toml = Toml.parse("[forward.sniper]\nshoot = 50\npeak_ratings = []\n");
        assertThrows(ParamsException.class, () -> ArchetypeShapesParams.fromToml(toml));
    }

    @Test
    void rejectsAMissingTable() {
        TomlParseResult toml = Toml.parse("[forward.sniper]\nshoot = 10\npeak_ratings = []\n");
        assertThrows(ParamsException.class, () -> ArchetypeShapesParams.fromToml(toml));
    }

    @Test
    void rejectsAPeakRatingThatIsNotARealRatingName() {
        TomlParseResult toml = Toml.parse("[forward.sniper]\nshoot = 10\npeak_ratings = [\"not_a_rating\"]\n");
        assertThrows(ParamsException.class, () -> ArchetypeShapesParams.fromToml(toml));
    }
}
