package com.hockeysim.engine.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteRivalryRepositoryTest {

    @Test
    void savingAndFindingRoundTrips(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("rivalries.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            long edmontonId = insertTeam(connection, "EDM");
            long calgaryId = insertTeam(connection, "CGY");

            RivalryRepository repository = new SqliteRivalryRepository(connection);
            RivalryRecord rivalry = new RivalryRecord(calgaryId, edmontonId, 50, "Battle of Alberta");
            repository.saveAll(List.of(rivalry));

            assertEquals(List.of(rivalry), repository.findAll());
        }
    }

    @Test
    void findingAllOnAnEmptyDatabaseReturnsEmptyList(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("empty.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);

            RivalryRepository repository = new SqliteRivalryRepository(connection);
            assertEquals(List.of(), repository.findAll());
        }
    }

    private long insertTeam(Connection connection, String abbrev) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                "INSERT INTO teams (abbrev, parody_name, conference, division) VALUES ('"
                    + abbrev + "', 'Parody', 'Western', 'Pacific')");
            try (var keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }
}
