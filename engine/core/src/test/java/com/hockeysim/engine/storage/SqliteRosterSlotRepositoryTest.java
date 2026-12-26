package com.hockeysim.engine.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.hockeysim.engine.model.RosterStatus;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteRosterSlotRepositoryTest {

    @Test
    void assigningAndFindingRoundTrips(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("roster_slots.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            long teamId = insertTeam(connection, "EDM");
            long playerId = insertPlayer(connection, "Connor", "McDavid");

            RosterSlotRepository repository = new SqliteRosterSlotRepository(connection);
            repository.assign(teamId, playerId, RosterStatus.ACTIVE, 12.5);

            List<RosterSlotRecord> loaded = repository.findByTeam(teamId);
            assertEquals(List.of(new RosterSlotRecord(teamId, playerId, RosterStatus.ACTIVE, 12.5)), loaded);
        }
    }

    @Test
    void assigningWithNullCapHitProxyRoundTrips(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("roster_slots_null.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            long teamId = insertTeam(connection, "EDM");
            long playerId = insertPlayer(connection, "Connor", "McDavid");

            RosterSlotRepository repository = new SqliteRosterSlotRepository(connection);
            repository.assign(teamId, playerId, RosterStatus.RESERVE, null);

            List<RosterSlotRecord> loaded = repository.findByTeam(teamId);
            assertEquals(List.of(new RosterSlotRecord(teamId, playerId, RosterStatus.RESERVE, null)), loaded);
        }
    }

    @Test
    void findingByTeamOnAnEmptyDatabaseReturnsEmptyList(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("empty.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            long teamId = insertTeam(connection, "EDM");

            RosterSlotRepository repository = new SqliteRosterSlotRepository(connection);
            assertEquals(List.of(), repository.findByTeam(teamId));
        }
    }

    @Test
    void reportsOnlyDuplicateNumbersOnTheActiveRoster(@TempDir Path tempDir) throws SQLException {
        try (Connection connection = Database.open(tempDir.resolve("jersey_conflicts.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            long teamId = insertTeam(connection, "EDM");
            long first = insertPlayer(connection, "First", "Player");
            long second = insertPlayer(connection, "Second", "Player");
            RosterSlotRepository repository = new SqliteRosterSlotRepository(connection);
            repository.assign(teamId, first, RosterStatus.ACTIVE, null);
            repository.assign(teamId, second, RosterStatus.RESERVE, null);
            assertEquals(List.of(), repository.findActiveJerseyConflicts());

            repository.assign(teamId, second, RosterStatus.ACTIVE, null);

            assertEquals(List.of(new JerseyConflict(teamId, 97, 2)), repository.findActiveJerseyConflicts());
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
                    + "', 'CAN', '2000-01-01', 'City', 'Region', 185, 88, 'LEFT', 'C', NULL, 0.0, 97, 0, 2018, 1, 1)");
            try (var keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }
}
