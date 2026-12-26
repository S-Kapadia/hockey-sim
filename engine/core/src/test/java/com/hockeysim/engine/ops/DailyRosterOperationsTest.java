package com.hockeysim.engine.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.RosterStatus;
import com.hockeysim.engine.sim.GameResult;
import com.hockeysim.engine.sim.GameSummary;
import com.hockeysim.engine.sim.InjuryEvent;
import com.hockeysim.engine.storage.*;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DailyRosterOperationsTest {
    @Test
    void seasonEndReturnsIrReleasesEmergencySigningsAndCapsEveryActiveRoster(@TempDir Path dir) throws Exception {
        try (Connection connection = Database.open(dir.resolve("season-end-roster.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            new SqliteTeamRepository(connection).saveAll(List.of(new TeamRecord("AAA", "A", "A", "A"),
                new TeamRecord("BBB", "B", "B", "B")));
            List<CalibrationRosterPlayer> ratings = new java.util.ArrayList<>();
            var slots = new SqliteRosterSlotRepository(connection);
            for (int id = 100; id < 106; id++) {
                seedPlayer(connection, id, "D"); slots.assign(1, id, id == 100 ? RosterStatus.RESERVE : RosterStatus.ACTIVE, null);
                ratings.add(rosterPlayer(id, 1, "D", 40 + id % 20));
            }
            for (int id = 1000; id < 1015; id++) {
                seedPlayer(connection, id, "C"); slots.assign(1, id, RosterStatus.ACTIVE, null);
                ratings.add(rosterPlayer(id, 1, "C", 40 + id % 25));
            }
            for (int id = 1100; id < 1102; id++) {
                seedPlayer(connection, id, "G"); slots.assign(1, id, RosterStatus.ACTIVE, null);
                ratings.add(rosterPlayer(id, 1, "G", 50));
            }
            seedPlayer(connection, 2001, "D");
            ratings.add(rosterPlayer(2001, 1, "D", 55));
            var freeAgents = new SqliteFreeAgentRepository(connection);
            assertThrows(StorageException.class, () -> freeAgents.signEmergency(2026, 2, 100,
                LocalDate.of(2026, 6, 1)), "an already-rostered player cannot be signed by a second team");
            freeAgents.add(2001);
            LocalDate end = LocalDate.of(2027, 7, 1);
            new SqliteInjuredReserveRepository(connection).place(100, 1, end.plusDays(30));

            int id = 3000;
            for (int index = 0; index < 8; index++, id++) {
                seedPlayer(connection, id, "D"); slots.assign(2, id, RosterStatus.ACTIVE, null);
                ratings.add(rosterPlayer(id, 2, "D", index == 0 ? 20 : 65));
            }
            for (int index = 0; index < 14; index++, id++) {
                seedPlayer(connection, id, "C"); slots.assign(2, id, RosterStatus.ACTIVE, null);
                ratings.add(rosterPlayer(id, 2, "C", 60));
            }
            for (int index = 0; index < 2; index++, id++) {
                seedPlayer(connection, id, "G"); slots.assign(2, id, RosterStatus.ACTIVE, null);
                ratings.add(rosterPlayer(id, 2, "G", 60));
            }

            DailyRosterOperations operations = new DailyRosterOperations(connection, 2026, List.of(1L, 2L), ratings);
            freeAgents.signEmergency(2026, 1, 2001, end.minusDays(1));
            assertEquals(1, scalar(connection, "SELECT preferred_jersey_number FROM players WHERE id=2001"));
            operations.finishSeason(end);

            assertTrue(new SqliteInjuredReserveRepository(connection).findAll().isEmpty());
            assertTrue(freeAgents.findActiveEmergencySignings(2026).isEmpty());
            assertTrue(freeAgents.findEligible().stream().anyMatch(player -> player.playerId() == 2001));
            assertEquals(23, slots.findByTeam(1).stream().filter(slot -> slot.status() == RosterStatus.ACTIVE).count());
            assertEquals(23, slots.findByTeam(2).stream().filter(slot -> slot.status() == RosterStatus.ACTIVE).count());
            assertEquals(2, new SqliteDailyRosterHistoryRepository(connection).findAll(2026).stream()
                .filter(snapshot -> snapshot.operationPoint().equals("SEASON_END")).count());
        }
    }

    @Test
    void emergencySigningFillsInjuredDefenseThenReturnsToPoolWhenIrPlayerReturns(@TempDir Path dir) throws SQLException {
        try (Connection connection = Database.open(dir.resolve("daily-roster.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            new SqliteTeamRepository(connection).saveAll(List.of(new TeamRecord("AAA", "A", "A", "A"),
                new TeamRecord("BBB", "B", "B", "B")));
            for (int i = 100; i < 106; i++) seedPlayer(connection, i, "D");
            for (int i = 1000; i < 1015; i++) seedPlayer(connection, i, "C");
            for (int i = 1100; i < 1102; i++) seedPlayer(connection, i, "G");
            seedPlayer(connection, 2001, "D"); seedPlayer(connection, 2002, "D");
            var slots = new SqliteRosterSlotRepository(connection);
            for (int id = 100; id < 106; id++) slots.assign(1, id, RosterStatus.ACTIVE, null);
            for (int id = 1000; id < 1015; id++) slots.assign(1, id, RosterStatus.ACTIVE, null);
            for (int id = 1100; id < 1102; id++) slots.assign(1, id, RosterStatus.ACTIVE, null);
            var freeAgents = new SqliteFreeAgentRepository(connection);
            freeAgents.add(2002); freeAgents.add(2001);

            long gameId = (2026L << 32) | 9;
            LocalDate injuryDate = LocalDate.of(2026, 10, 1);
            new SqliteScheduleRepository(connection).saveAll(List.of(
                new ScheduleGameRecord(gameId, 2026, injuryDate, 1, 2, "evening")));
            GameSummary summary = new GameSummary(List.of(), List.of(), 0, 0, Map.of(), 0, 0, 0, 0,
                0, 0, 0, 0, 0, 0, List.of(new InjuryEvent(1, 101, 1, 300, 14)), List.of(), Map.of(), Map.of());
            new GameResultWriter(connection).write(new GameResult(gameId, injuryDate, 1, 2, 0, 0, false, false,
                summary, List.of(), List.of(), List.of(), List.of()));

            DailyRosterOperations operations = new DailyRosterOperations(connection, 2026, List.of(1L));
            operations.afterGames(injuryDate);
            var controllers = operations.beforeGames(injuryDate.plusDays(1));
            assertEquals(new RosterDepthMinimum(1, 15, 6), operations.minimumHealthyDepthByTeam().getFirst());
            assertTrue(controllers.get(1L).chooseLines(new com.hockeysim.engine.seam.TeamView(1))
                .defensePairs().stream().flatMap(List::stream).anyMatch(id -> id == 2001));
            assertEquals(RosterStatus.RESERVE, slots.findByTeam(1).stream().filter(s -> s.playerId() == 101)
                .findFirst().orElseThrow().status());
            assertEquals(1, new SqliteInjuredReserveRepository(connection).findAll().stream()
                .filter(ir -> ir.playerId() == 101).count());
            assertEquals(1, freeAgents.countEmergencySigningsByTeam(2026).get(1L));
            assertFalse(freeAgents.findEligible().stream().anyMatch(p -> p.playerId() == 2001));

            operations.beforeGames(injuryDate.plusDays(14));
            assertTrue(new SqliteInjuredReserveRepository(connection).findAll().isEmpty());
            List<RosterSlotRecord> finalSlots = slots.findByTeam(1);
            assertEquals(23, finalSlots.stream().filter(s -> s.status() == RosterStatus.ACTIVE).count());
            assertEquals(0, finalSlots.stream().filter(s -> s.status() == RosterStatus.RESERVE).count());
            assertEquals(RosterStatus.ACTIVE, finalSlots.stream().filter(s -> s.playerId() == 101)
                .findFirst().orElseThrow().status());
            assertEquals(RosterStatus.ACTIVE, finalSlots.stream().filter(s -> s.playerId() == 100)
                .findFirst().orElseThrow().status());
            assertTrue(freeAgents.findEligible().stream().anyMatch(p -> p.playerId() == 2001));
            assertEquals(1, scalar(connection, "SELECT COUNT(*) FROM emergency_signing_returns"));
        }
    }

    private static void seedPlayer(Connection connection, long id, String position) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO players (id, first_name, last_name, nationality, birth_date, birthplace_city,
                    birthplace_region, height_cm, weight_kg, handedness, primary_position,
                    secondary_position_familiarity, preferred_jersey_number, is_udfa)
                VALUES (?, 'Test', ?, 'CAN', '2000-01-01', 'Toronto', 'ON', 180, 80, 'L', ?, 0, 10, 1)
                """)) {
            statement.setLong(1, id); statement.setString(2, Long.toString(id)); statement.setString(3, position);
            statement.executeUpdate();
        }
    }

    private static CalibrationRosterPlayer rosterPlayer(long id, long teamId, String position, int ovr) {
        return new CalibrationRosterPlayer(id, teamId, position, ovr, 50, 50, 50, 50);
    }

    private static int scalar(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getInt(1);
        }
    }
}
