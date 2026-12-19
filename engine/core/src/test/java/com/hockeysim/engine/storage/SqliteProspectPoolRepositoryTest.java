package com.hockeysim.engine.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteProspectPoolRepositoryTest {

    @Test
    void addingAndFindingRoundTrips(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("prospect_pool.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            long teamId = insertTeam(connection, "EDM");
            long playerA = insertPlayer(connection, "Prospect", "A");
            long playerB = insertPlayer(connection, "Prospect", "B");

            ProspectPoolRepository repository = new SqliteProspectPoolRepository(connection);
            repository.add(teamId, playerA);
            repository.add(teamId, playerB);

            List<Long> loaded = repository.findByTeam(teamId);
            assertEquals(List.of(playerA, playerB), loaded);
        }
    }

    @Test
    void findingByTeamOnAnEmptyDatabaseReturnsEmptyList(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("empty.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            long teamId = insertTeam(connection, "EDM");

            ProspectPoolRepository repository = new SqliteProspectPoolRepository(connection);
            assertEquals(List.of(), repository.findByTeam(teamId));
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

    private long insertPlayer(Connection connection, String firstName, String lastName) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                "INSERT INTO players (first_name, last_name, nationality, birth_date, birthplace_city, "
                    + "birthplace_region, height_cm, weight_kg, handedness, primary_position, "
                    + "secondary_position, secondary_position_familiarity, preferred_jersey_number, is_udfa, "
                    + "draft_year, draft_round, draft_overall_pick) VALUES ('" + firstName + "', '" + lastName
                    + "', 'CAN', '2000-01-01', 'City', 'Region', 185, 88, 'LEFT', 'C', NULL, 0.0, 97, 1, NULL, NULL, NULL)");
            try (var keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }
}
