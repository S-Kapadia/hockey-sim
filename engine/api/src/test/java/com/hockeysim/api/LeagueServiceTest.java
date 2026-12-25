package com.hockeysim.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.hockeysim.engine.calendar.Phase;
import com.hockeysim.engine.params.ParamsVersion;
import com.hockeysim.engine.storage.CalendarStateRecord;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.LeagueRecord;
import com.hockeysim.engine.storage.MigrationRunner;
import com.hockeysim.engine.storage.Migrations;
import com.hockeysim.engine.storage.SqliteCalendarStateRepository;
import com.hockeysim.engine.storage.SqliteLeagueRepository;
import java.sql.Connection;
import java.time.Instant;
import java.time.LocalDate;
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

    @Test
    void explicitOpenMigratesAnOlderSaveBeforeReadRequests() throws Exception {
        Path saves = temp.resolve("legacy-saves");
        Files.createDirectories(saves);
        Path oldSave = saves.resolve("Legacy.sqlite");
        try (Connection connection = Database.open(oldSave)) {
            new MigrationRunner().migrate(connection, Migrations.ALL.subList(0, 6));
            new SqliteLeagueRepository(connection).save(new LeagueRecord("Legacy", 71, 2026,
                LocalDate.of(2026, 9, 15), new ParamsVersion("test", "hash"), Instant.EPOCH));
            new SqliteCalendarStateRepository(connection).save(
                new CalendarStateRecord(LocalDate.of(2026, 9, 15), Phase.PRESEASON, 2026, 20));
        }
        LeagueService service = new LeagueService(saves, Path.of(System.getProperty("paramsDir")));

        assertEquals("Legacy", service.openForSimulation("Legacy").name());
        try (Connection connection = Database.open(oldSave)) {
            assertEquals(14, new MigrationRunner().schemaVersion(connection));
        }
    }

    @Test
    void explicitOpenReportsAnUnmigratableSaveAsIncompatible() throws Exception {
        Path saves = temp.resolve("broken-saves");
        Files.createDirectories(saves);
        try (Connection connection = Database.open(saves.resolve("Broken.sqlite"));
                var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY)");
            statement.execute("INSERT INTO schema_migrations (version) VALUES (6)");
        }
        LeagueService service = new LeagueService(saves, Path.of(System.getProperty("paramsDir")));

        assertThrows(SaveIncompatibleException.class, () -> service.openForSimulation("Broken"));
    }

    private static void assertTrueDirectoryContainsOnlySave(Path saves) {
        try (var files = Files.list(saves)) {
            assertEquals("Test_League-1.sqlite", files.findFirst().orElseThrow().getFileName().toString());
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }
}
