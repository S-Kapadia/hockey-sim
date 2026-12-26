package com.hockeysim.engine.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MigrationRunnerTest {

    @Test
    void migratingAnEmptyDatabaseCreatesTheExpectedTables(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("empty.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);

            assertTrue(tableExists(connection, "league"));
            assertTrue(tableExists(connection, "calendar_state"));
            assertTrue(tableExists(connection, "schema_migrations"));
            assertTrue(tableExists(connection, "teams"));
            assertTrue(tableExists(connection, "players"));
            assertTrue(tableExists(connection, "rivalries"));
            assertTrue(tableExists(connection, "schedule_games"));
            assertTrue(tableExists(connection, "games"));
            assertTrue(tableExists(connection, "goal_events"));
            assertTrue(tableExists(connection, "skater_game_stats"));
            assertTrue(tableExists(connection, "goalie_game_stats"));
            assertTrue(tableExists(connection, "team_game_stats"));
            assertTrue(tableExists(connection, "game_three_stars"));
            assertTrue(tableExists(connection, "injury_events"));
            assertTrue(tableExists(connection, "free_agent_pool"));
            assertTrue(tableExists(connection, "emergency_signings"));
            assertTrue(tableExists(connection, "injured_reserve"));
            assertTrue(tableExists(connection, "playoff_series"));
            assertTrue(tableExists(connection, "daily_roster_counts"));
            assertTrue(tableExists(connection, "schedule_games"));
            assertEquals(Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15), appliedVersions(connection));
        }
    }

    @Test
    void migratingTwiceIsIdempotent(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("twice.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            MigrationRunner runner = new MigrationRunner();
            runner.migrate(connection, Migrations.ALL);
            runner.migrate(connection, Migrations.ALL);

            assertEquals(Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15), appliedVersions(connection));
        }
    }

    @Test
    void upgradesAnOlderSaveFromItsRecordedVersion(@TempDir Path tempDir) throws SQLException {
        try (Connection connection = Database.open(tempDir.resolve("old.sqlite"))) {
            MigrationRunner runner = new MigrationRunner();
            runner.migrate(connection, Migrations.ALL.subList(0, 6));

            assertEquals(6, runner.schemaVersion(connection));
            assertFalse(runner.isCurrent(connection, Migrations.ALL));
            runner.migrate(connection, Migrations.ALL);

            assertEquals(15, runner.schemaVersion(connection));
            assertTrue(runner.isCurrent(connection, Migrations.ALL));
        }
    }

    @Test
    void seasonEndHistoryMigrationPreservesPriorDailyCountsAndAllowsFinalSnapshot(@TempDir Path tempDir) throws SQLException {
        try (Connection connection = Database.open(tempDir.resolve("roster-history-v14.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL.subList(0, 14));
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("INSERT INTO teams (abbrev, parody_name, conference, division) VALUES ('AAA','A','E','E')");
                statement.executeUpdate("INSERT INTO daily_roster_counts VALUES (2026,'2026-10-01','PRE_GAME',1,23)");
            }
            new MigrationRunner().migrate(connection, Migrations.ALL);
            var history = new SqliteDailyRosterHistoryRepository(connection);
            assertEquals(23, history.findAll(2026).getFirst().activeCount());
            history.save(2026, java.time.LocalDate.of(2027, 7, 1), "SEASON_END",
                java.util.List.of(new RosterCountPeak(1, 22, java.time.LocalDate.of(2027, 7, 1), "SEASON_END")));
            assertEquals(2, history.findAll(2026).size());
        }
    }

    @Test
    void rejectsSavesWithNewerSchemaVersions(@TempDir Path tempDir) throws SQLException {
        try (Connection connection = Database.open(tempDir.resolve("future.sqlite"));
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY)");
            statement.execute("INSERT INTO schema_migrations (version) VALUES (99)");

            assertThrows(SQLException.class, () -> new MigrationRunner().migrate(connection, Migrations.ALL));
        }
    }

    private boolean tableExists(Connection connection, String name) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name='" + name + "'")) {
            return resultSet.next();
        }
    }

    private Set<Integer> appliedVersions(Connection connection) throws SQLException {
        Set<Integer> versions = new HashSet<>();
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery("SELECT version FROM schema_migrations")) {
            while (resultSet.next()) {
                versions.add(resultSet.getInt("version"));
            }
        }
        return versions;
    }
}
