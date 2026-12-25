package com.hockeysim.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LeagueServiceTest {
    @TempDir Path temp;

    @Test
    void createsListsOpensAndComputesStandingsForGeneratedLeague() {
        Path saves = temp.resolve("saves");
        Path params = Path.of(System.getProperty("paramsDir")).toAbsolutePath();
        LeagueService service = new LeagueService(saves, params);

        var created = service.create("Test_League-1", 42L);

        assertEquals("Test_League-1", created.id());
        assertEquals("Test_League-1", service.open(created.id()).name());
        assertEquals(1, service.list().size());
        var standings = service.standings(created.id(), created.season());
        assertEquals(32, standings.teams().size());
        assertEquals(1, standings.teams().getFirst().rank());
        assertEquals(0, standings.teams().getFirst().gp());
        assertEquals(0, standings.teams().getFirst().l10Wins());
        assertTrueDirectoryContainsOnlySave(saves);
    }

    @Test
    void rejectsUnsafeNameBeforeResolvingSavePath() {
        LeagueService service = new LeagueService(temp.resolve("saves"), Path.of(System.getProperty("paramsDir")));
        assertThrows(IllegalArgumentException.class, () -> service.create("../outside", 1));
        assertThrows(IllegalArgumentException.class, () -> service.open("bad/name"));
    }

    private static void assertTrueDirectoryContainsOnlySave(Path saves) {
        try (var files = Files.list(saves)) {
            assertEquals("Test_League-1.sqlite", files.findFirst().orElseThrow().getFileName().toString());
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }
}
