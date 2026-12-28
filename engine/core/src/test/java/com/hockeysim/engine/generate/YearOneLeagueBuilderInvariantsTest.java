package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.MigrationRunner;
import com.hockeysim.engine.storage.Migrations;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YearOneLeagueBuilderInvariantsTest {

    @Test
    void everyInvariantHolds(@TempDir Path tempDir) throws Exception {
        Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        Path file = tempDir.resolve("league.sqlite");

        try (Connection connection = Database.open(file)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            YearOneLeagueBuilder.build(connection, params, 2026, new RngStreams(777L));

            assertCount(connection, "SELECT COUNT(*) FROM teams", 32);

            // Every source slot is preserved; undersized templates receive generated depth to reach 23.
            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery(
                        "SELECT t.abbrev, COUNT(*) AS n FROM roster_slots rs JOIN teams t ON t.id = rs.team_id GROUP BY t.abbrev")) {
                while (rs.next()) {
                    String abbrev = rs.getString("abbrev");
                    int actual = rs.getInt("n");
                    int expected = Math.max(23, params.rosterTemplates().teams().get(abbrev).size());
                    assertEquals(expected, actual, "roster size mismatch for " + abbrev);
                }
            }

            // At least 2 goalies on every team's roster_slots (not just ACTIVE).
            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery(
                        "SELECT t.abbrev, COUNT(*) AS n FROM roster_slots rs "
                            + "JOIN teams t ON t.id = rs.team_id JOIN players p ON p.id = rs.player_id "
                            + "WHERE p.primary_position = 'G' GROUP BY t.abbrev")) {
                while (rs.next()) {
                    assertTrue(rs.getInt("n") >= 2, "team " + rs.getString("abbrev") + " has fewer than 2 goalies");
                }
            }

            // ACTIVE count never exceeds 23, and is capped by roster size for undersized teams.
            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery(
                        "SELECT team_id, COUNT(*) AS n FROM roster_slots WHERE roster_status = 'ACTIVE' GROUP BY team_id")) {
                while (rs.next()) {
                    assertTrue(rs.getInt("n") <= 23);
                    assertTrue(rs.getInt("n") >= 23, "team_id " + rs.getLong("team_id") + " has fewer than 23 active players");
                }
            }

            // Decision 17: ACTIVE has at least 2 G and at least 7 D on every
            // team whose roster_slots actually contains that many -- i.e. the
            // guarantee is min(target, rosterCountForThatPosition), not a flat
            // floor. ADAPTATION (task C5): the brief's comment claimed every
            // real 2026-27 template has >=7 D, but OTT's real template
            // (params/fitted/roster_templates_2026-27.json) only has 6 D
            // total, so ActiveRosterSelector (Math.min(MIN_D, d.size())) can
            // never put 7 D on OTT's active roster. Compare against each
            // team's total D/G count on roster_slots instead of a flat 7/2.
            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery(
                        "SELECT t.abbrev, p.primary_position AS pos, COUNT(*) AS n FROM roster_slots rs "
                            + "JOIN teams t ON t.id = rs.team_id JOIN players p ON p.id = rs.player_id "
                            + "WHERE p.primary_position IN ('G', 'D') GROUP BY t.abbrev, p.primary_position")) {
                java.util.Map<String, Integer> totalGoalies = new java.util.HashMap<>();
                java.util.Map<String, Integer> totalD = new java.util.HashMap<>();
                while (rs.next()) {
                    String abbrev = rs.getString("abbrev");
                    int n = rs.getInt("n");
                    if (rs.getString("pos").equals("G")) { totalGoalies.put(abbrev, n); } else { totalD.put(abbrev, n); }
                }

                java.util.Map<String, Integer> activeGoalies = new java.util.HashMap<>();
                java.util.Map<String, Integer> activeD = new java.util.HashMap<>();
                try (Statement s2 = connection.createStatement();
                        ResultSet rs2 = s2.executeQuery(
                            "SELECT t.abbrev, p.primary_position AS pos, COUNT(*) AS n FROM roster_slots rs "
                                + "JOIN teams t ON t.id = rs.team_id JOIN players p ON p.id = rs.player_id "
                                + "WHERE rs.roster_status = 'ACTIVE' AND p.primary_position IN ('G', 'D') "
                                + "GROUP BY t.abbrev, p.primary_position")) {
                    while (rs2.next()) {
                        String abbrev = rs2.getString("abbrev");
                        int n = rs2.getInt("n");
                        if (rs2.getString("pos").equals("G")) { activeGoalies.put(abbrev, n); } else { activeD.put(abbrev, n); }
                    }
                }

                for (String abbrev : totalGoalies.keySet()) {
                    int expected = Math.min(2, totalGoalies.get(abbrev));
                    assertTrue(activeGoalies.getOrDefault(abbrev, 0) >= expected,
                        abbrev + " has fewer than " + expected + " ACTIVE goalies");
                }
                for (String abbrev : totalD.keySet()) {
                    int expected = Math.min(7, totalD.get(abbrev));
                    assertTrue(activeD.getOrDefault(abbrev, 0) >= expected,
                        abbrev + " has fewer than " + expected + " ACTIVE D");
                }
            }

            // Decision: nothing generated below the hard floors anywhere --
            // rostered, pooled, or FA -- 25 for skaters, 30 for goalies.
            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery(
                        "SELECT MIN(ovr) AS min_ovr FROM skater_ratings")) {
                rs.next();
                assertTrue(rs.getInt("min_ovr") >= 25, "a skater was generated below the OVR floor of 25");
            }
            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery(
                        "SELECT MIN(ovr) AS min_ovr FROM goalie_ratings")) {
                rs.next();
                assertTrue(rs.getInt("min_ovr") >= 30, "a goalie was generated below the OVR floor of 30");
            }

            // Prospect pool <= 30 per team.
            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery("SELECT team_id, COUNT(*) AS n FROM prospect_pool GROUP BY team_id")) {
                while (rs.next()) {
                    assertTrue(rs.getInt("n") <= 30);
                }
            }

            // No player on two teams' roster_slots.
            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery(
                        "SELECT player_id, COUNT(DISTINCT team_id) AS n FROM roster_slots GROUP BY player_id HAVING n > 1")) {
                assertTrue(!rs.next(), "a player is rostered on more than one team");
            }

            // Every team in exactly one division (and by construction exactly one conference).
            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery("SELECT abbrev, COUNT(DISTINCT division) AS n FROM teams GROUP BY abbrev HAVING n != 1")) {
                assertTrue(!rs.next());
            }
        }
    }

    private void assertCount(Connection connection, String sql, int expected) throws Exception {
        try (Statement s = connection.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            assertEquals(expected, rs.getInt(1));
        }
    }
}
