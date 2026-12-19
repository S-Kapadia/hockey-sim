package com.hockeysim.engine.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteTeamRepositoryTest {

    @Test
    void savingAndFindingRoundTrips(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("teams.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            TeamRepository repository = new SqliteTeamRepository(connection);

            TeamRecord edmonton = new TeamRecord("EDM", "Edmonton Mall Rats", "Western", "Pacific");
            TeamRecord calgary = new TeamRecord("CGY", "Calgary Stampeding Bulls", "Western", "Pacific");
            repository.saveAll(List.of(edmonton, calgary));

            List<TeamRecord> loaded = repository.findAll();
            assertEquals(List.of(calgary, edmonton), loaded);

            long edmontonId = repository.findIdByAbbrev("EDM");
            assertTrue(edmontonId > 0);
        }
    }

    @Test
    void findingAllOnAnEmptyDatabaseReturnsEmptyList(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("empty.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            TeamRepository repository = new SqliteTeamRepository(connection);

            assertEquals(List.of(), repository.findAll());
        }
    }
}
