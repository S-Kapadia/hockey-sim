package com.hockeysim.engine.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.ParamsVersion;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteLeagueRepositoryTest {

    @Test
    void savingAndFindingRoundTrips(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("league.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            LeagueRepository repository = new SqliteLeagueRepository(connection);

            LeagueRecord record = new LeagueRecord(
                "Test League", 42L, 2026, LocalDate.of(2026, 10, 1),
                new ParamsVersion("0.1.0", "abc123"), Instant.parse("2026-12-16T00:00:00Z"));
            repository.save(record);

            Optional<LeagueRecord> loaded = repository.find();
            assertTrue(loaded.isPresent());
            assertEquals(record, loaded.get());
        }
    }

    @Test
    void findingOnAnEmptyDatabaseReturnsEmpty(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("empty.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            LeagueRepository repository = new SqliteLeagueRepository(connection);

            assertEquals(Optional.empty(), repository.find());
        }
    }
}
