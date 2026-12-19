package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class ParodyNamesParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        Set<String> validAbbrevs = realAbbrevs();
        var toml = Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/parody_names.toml"));

        ParodyNamesParams params = ParodyNamesParams.fromToml(toml, validAbbrevs);

        assertEquals("Toronto Delays", params.name("TOR"));
    }

    @Test
    void rejectsAnUnknownTeamAbbreviation() {
        var toml = Toml.parse("ZZZ = \"Nowhere Nobodies\"\nEDM = \"Edmonton Mall Rats\"\n");
        assertThrows(ParamsException.class, () -> ParodyNamesParams.fromToml(toml, Set.of("EDM", "CGY")));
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
