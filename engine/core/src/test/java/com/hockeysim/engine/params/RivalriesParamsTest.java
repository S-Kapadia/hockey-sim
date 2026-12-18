package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class RivalriesParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        Set<String> validAbbrevs = realAbbrevs();
        var toml = Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/rivalries.toml"));

        RivalriesParams params = RivalriesParams.fromToml(toml, validAbbrevs);

        assertEquals(32, params.rivalries().size());
    }

    @Test
    void rejectsAnUnknownTeamAbbreviation() {
        var toml = Toml.parse("[[rivalry]]\nteam_a = \"ZZZ\"\nteam_b = \"EDM\"\nstrength = 50\nlabel = \"x\"\n");
        assertThrows(ParamsException.class, () -> RivalriesParams.fromToml(toml, Set.of("EDM", "CGY")));
    }

    private Set<String> realAbbrevs() throws Exception {
        var root = new ObjectMapper().readTree(
            Path.of(System.getProperty("paramsDir"), "fitted/conference_divisions_2026-27.json").toFile());
        return java.util.stream.StreamSupport.stream(
            java.util.Spliterators.spliteratorUnknownSize(
                root.get("teams").elements(), java.util.Spliterator.ORDERED), false)
            .map(node -> node.get("team").asText())
            .collect(Collectors.toUnmodifiableSet());
    }
}
