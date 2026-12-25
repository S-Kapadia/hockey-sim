package com.hockeysim.engine.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.sim.GameResult;
import com.hockeysim.engine.sim.GameSummary;
import com.hockeysim.engine.sim.GoalEvent;
import com.hockeysim.engine.sim.Strength;
import com.hockeysim.engine.sim.SkaterGameStats;
import com.hockeysim.engine.sim.SkaterGameComponents;
import com.hockeysim.engine.sim.GoalieGameStats;
import com.hockeysim.engine.sim.GoalieGameComponents;
import com.hockeysim.engine.sim.TeamGameStats;
import com.hockeysim.engine.sim.TeamGameComponents;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GameStorageTest {
    @Test
    void migrationIsRepeatableAndScheduleRepositorySortsDeterministically(@TempDir Path dir) throws SQLException {
        try (Connection connection = Database.open(dir.resolve("schedule.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            new MigrationRunner().migrate(connection, Migrations.ALL);
            assertEquals(13, scalar(connection, "SELECT COUNT(*) FROM schema_migrations"));
            assertEquals(1, scalar(connection, "SELECT COUNT(*) FROM pragma_table_info('skater_game_stats') WHERE name='individual_xg'"));
            new TeamRepositoryFixture(connection).addTeams();
            var repository = new SqliteScheduleRepository(connection);
            var schedule = List.of(new ScheduleGameRecord(2026001, 2026,
                LocalDate.of(2026, 10, 1), 1, 2, "evening"));
            repository.saveAll(schedule);
            repository.saveAll(schedule);
            assertEquals(1, repository.findSeason(2026).size());
            assertEquals(schedule.get(0), repository.findByDate(2026, schedule.get(0).date()).get(0));
        }
    }

    @Test
    void scheduleIsPersistedIdempotentlyAndMismatchIsRejectedAcrossReopen(@TempDir Path dir) throws SQLException {
        Path file = dir.resolve("idempotent-schedule.sqlite");
        var expected = List.of(
            new ScheduleGameRecord(2026001, 2026, LocalDate.of(2026, 10, 1), 1, 2, "evening"),
            new ScheduleGameRecord(2026002, 2026, LocalDate.of(2026, 10, 3), 2, 1, "afternoon"));
        try (Connection connection = Database.open(file)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            new TeamRepositoryFixture(connection).addTeams();
            var repository = new SqliteScheduleRepository(connection);
            repository.saveSeasonIfAbsent(2026, expected);
            repository.saveSeasonIfAbsent(2026, expected);
            assertEquals(expected, repository.findSeason(2026));
            assertTrue(connection.getAutoCommit());
        }
        try (Connection connection = Database.open(file)) {
            var repository = new SqliteScheduleRepository(connection);
            assertEquals(expected, repository.findSeason(2026));
            var changed = List.of(expected.get(0), new ScheduleGameRecord(2026002, 2026,
                LocalDate.of(2026, 10, 4), 2, 1, "afternoon"));
            assertThrows(StorageException.class, () -> repository.saveSeasonIfAbsent(2026, changed));
            assertEquals(expected, repository.findSeason(2026));
            assertTrue(connection.getAutoCommit());
        }
    }

    @Test
    void writesGameAndGoalSummaryAtomically(@TempDir Path dir) throws SQLException {
        try (Connection connection = Database.open(dir.resolve("game.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            new TeamRepositoryFixture(connection).addTeams();
            seedPlayer(connection, 101, "Goal", "Scorer");
            seedPlayer(connection, 102, "Goalie", "Keeper");
            long home = 1;
            long away = 2;
            long gameId = 2026L << 32 | 1;
            new SqliteScheduleRepository(connection).saveAll(List.of(
                new ScheduleGameRecord(gameId, 2026, LocalDate.of(2026, 10, 1), home, away, "evening")));
            GameResult result = new GameResult(gameId, LocalDate.of(2026, 10, 1), home, away, 1, 0, false, false,
                new GameSummary(List.of(), List.of(), 0, 0, java.util.Map.of(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                    List.of(new com.hockeysim.engine.sim.InjuryEvent(home, 101, 1, 1200, 14)),
                    List.of(new com.hockeysim.engine.sim.ReboundEvent(1, 1200, away, 102, 101, "WRIST", "glove_high")),
                    java.util.Map.of(), java.util.Map.of()),
                List.of(new GoalEvent(gameId, 1, 1, 1234, home,
                    101, OptionalLong.empty(), OptionalLong.empty(), Strength.EVEN_STRENGTH, "wrist", "slot",
                    false, false, true, false, true)), List.of(new SkaterGameStats(gameId, home, 101, 1, 0, 0,
                        2, 1, 0, 1, 900, 800, 100, 0, 20, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                        new SkaterGameComponents(1, 0, 0, 0, 1, 0, 0, 0, 1, 1, 0.4,
                            java.util.Map.of("wrist", 1), java.util.Map.of("wrist", 2),
                            2, 1, 2, 1, 0.4, 0.2, 1, 0, 2, 1, 0, 1, 0, 1, 0, 0, 0))),
                List.of(new GoalieGameStats(gameId, away, 102, true, 3600, 30, 29, 1, 1.5, 2, 0, 0, 0,
                    new GoalieGameComponents(1, 0, 0, java.util.Map.of("high", 5), java.util.Map.of("high", 6),
                        java.util.Map.of("glove", 8), java.util.Map.of("glove", 9)))),
                List.of(new TeamGameStats(gameId, home, 1, 0, 20, 10, 1.4, 1.1, 2, 1, 1, 0, 12, 10, 5, 7, 2,
                    new TeamGameComponents(4, 3))));
            new GameResultWriter(connection).write(result);
            assertEquals(1, new SqliteGameRepository(connection).findGame(gameId).orElseThrow().homeGoals());
            assertEquals(1, new SqliteGameRepository(connection).findSeason(2026).size());
            assertEquals(1, scalar(connection, "SELECT COUNT(*) FROM goal_events WHERE game_id = " + gameId));
            assertEquals(1, scalar(connection, "SELECT COUNT(*) FROM rebound_events WHERE game_id = " + gameId));
            assertEquals(14, scalar(connection, "SELECT duration_days FROM injury_events WHERE game_id = " + gameId));
            assertEquals(1, new SqliteGameRepository(connection).findInjuries(2026).size());
            var seasonTotals = new SqliteSeasonStatsRepository(connection).aggregate(2026);
            assertEquals(1, seasonTotals.games());
            assertEquals(1, seasonTotals.gameGoals());
            assertEquals(1, seasonTotals.teamGoalsFor());
            assertEquals(0, seasonTotals.teamGoalsAgainst());
            assertEquals(1, seasonTotals.skaterGoals());
            assertEquals(1, seasonTotals.goalEvents());
            assertEquals(1, scalar(connection, "SELECT power_play_goals FROM skater_game_stats WHERE game_id = " + gameId));
            assertEquals(2, scalar(connection, "SELECT five_on_five_attempts_for FROM skater_game_stats WHERE game_id = " + gameId));
            try (var statement = connection.createStatement(); var row = statement.executeQuery(
                    "SELECT goals_by_type_json FROM skater_game_stats WHERE game_id = " + gameId)) {
                row.next(); assertEquals("{\"wrist\":1}", row.getString(1));
            }
            assertEquals(1, scalar(connection, "SELECT wins FROM goalie_game_stats WHERE game_id = " + gameId));
            assertEquals(4, scalar(connection, "SELECT power_play_shots FROM team_game_stats WHERE game_id = " + gameId));
            assertTrue(connection.getAutoCommit());
        }
    }

    @Test
    void rollsBackGameWhenPlayerStatsWriteFails(@TempDir Path dir) throws SQLException {
        try (Connection connection = Database.open(dir.resolve("rollback.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            new TeamRepositoryFixture(connection).addTeams();
            long gameId = 2026L << 32 | 2;
            new SqliteScheduleRepository(connection).saveAll(List.of(
                new ScheduleGameRecord(gameId, 2026, LocalDate.of(2026, 10, 1), 1, 2, "evening")));
            GameResult result = new GameResult(gameId, LocalDate.of(2026, 10, 1), 1, 2, 0, 0, false, false,
                new GameSummary(List.of(), List.of(), 0, 0), List.of(), List.of(), List.of(), List.of());
            PlayerGameStatsRepository failing = new PlayerGameStatsRepository() {
                @Override public void saveSkaterStats(GameResult ignored) { throw new StorageException("test", null); }
                @Override public void saveGoalieStats(GameResult ignored) {}
            };
            assertThrows(StorageException.class, () -> new GameResultWriter(connection,
                new SqliteGameRepository(connection), failing).write(result));
            assertFalse(new SqliteGameRepository(connection).findGame(gameId).isPresent());
            assertTrue(connection.getAutoCommit());
        }
    }

    @Test
    void rollsBackTheWholeDateWhenOneGameInBatchFails(@TempDir Path dir) throws SQLException {
        try (Connection connection = Database.open(dir.resolve("batch-rollback.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            new TeamRepositoryFixture(connection).addTeams();
            long firstId = 2026L << 32 | 11;
            long secondId = 2026L << 32 | 12;
            LocalDate date = LocalDate.of(2026, 10, 1);
            new SqliteScheduleRepository(connection).saveAll(List.of(
                new ScheduleGameRecord(firstId, 2026, date, 1, 2, "afternoon"),
                new ScheduleGameRecord(secondId, 2026, date, 2, 1, "evening")));
            int[] writes = {0};
            PlayerGameStatsRepository failing = new PlayerGameStatsRepository() {
                @Override public void saveSkaterStats(GameResult ignored) {
                    if (++writes[0] == 2) throw new StorageException("test batch failure", null);
                }
                @Override public void saveGoalieStats(GameResult ignored) {}
            };
            var empty = new GameSummary(List.of(), List.of(), 0, 0);
            GameResult first = new GameResult(firstId, date, 1, 2, 1, 0, false, false,
                empty, List.of(), List.of(), List.of(), List.of());
            GameResult second = new GameResult(secondId, date, 2, 1, 0, 1, false, false,
                empty, List.of(), List.of(), List.of(), List.of());

            assertThrows(StorageException.class, () -> new GameResultWriter(connection,
                new SqliteGameRepository(connection), failing).writeBatch(List.of(second, first)));
            var games = new SqliteGameRepository(connection);
            assertFalse(games.findGame(firstId).isPresent());
            assertFalse(games.findGame(secondId).isPresent());
            assertTrue(connection.getAutoCommit());
        }
    }

    private static void seedPlayer(Connection connection, long id, String first, String last) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO players (id, first_name, last_name, nationality, birth_date, birthplace_city,
                    birthplace_region, height_cm, weight_kg, handedness, primary_position,
                    secondary_position_familiarity, preferred_jersey_number, is_udfa)
                VALUES (?, ?, ?, 'CAN', '2000-01-01', 'Toronto', 'ON', 180, 80, 'L', 'C', 0, 10, 0)
                """)) {
            statement.setLong(1, id); statement.setString(2, first); statement.setString(3, last);
            statement.executeUpdate();
        }
    }

    private static long scalar(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement(); ResultSet row = statement.executeQuery(sql)) {
            return row.getLong(1);
        }
    }

    private static final class TeamRepositoryFixture {
        private final Connection connection;
        private TeamRepositoryFixture(Connection connection) { this.connection = connection; }
        private void addTeams() {
            new SqliteTeamRepository(connection).saveAll(List.of(
                new TeamRecord("AAA", "A", "A", "A"), new TeamRecord("BBB", "B", "B", "B")));
        }
    }
}
