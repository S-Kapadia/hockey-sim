package com.hockeysim.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.League;
import com.hockeysim.engine.model.LeagueConfig;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.storage.Database;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InspectProspectsCommandTest {

    @Test
    void writesOneRowPerNonNhlPlayerWithTeamRightsBlankForFreeAgents(@TempDir Path tempDir) throws Exception {
        Path save = tempDir.resolve("league.sqlite");
        Path csv = tempDir.resolve("prospects.csv");
        int startYear = 2026;

        Params params = ParamsLoader.load(Path.of(System.getProperty("repoRoot"), "params"));
        LeagueConfig config = new LeagueConfig("Test League", 777L, startYear, LocalDate.of(startYear, 10, 1));
        try (Connection connection = Database.open(save)) {
            League league = League.create(config, params.version(), connection, Clock.systemUTC());
            com.hockeysim.engine.generate.YearOneLeagueBuilder.build(
                connection, params, startYear, league.rngStreams());
        }

        InspectProspectsCommand.run(save, csv);

        List<String> lines = Files.readAllLines(csv);
        assertFalse(lines.isEmpty(), "CSV should have at least a header row");

        String header = lines.get(0);
        assertEquals(
            "name,age,position,team_rights,draft_year,draft_round,draft_pick,ovr,projected_potential,"
                + "hidden_ceiling_avg,dominant_archetype,dominant_weight_pct,secondary_archetype,"
                + "secondary_weight_pct,nationality",
            header);

        List<String> rows = lines.subList(1, lines.size());
        assertFalse(rows.isEmpty(), "expected at least one non-NHL player (prospects + FA pool)");

        // Every row's team_rights is either blank (FA pool) or a real 3-letter
        // team abbrev -- never garbage from a bad join.
        boolean sawBlankTeamRights = false;
        boolean sawPopulatedTeamRights = false;
        for (String row : rows) {
            String[] fields = row.split(",", -1);
            assertEquals(15, fields.length, "row has wrong column count: " + row);
            String teamRights = fields[3];
            if (teamRights.isEmpty()) {
                sawBlankTeamRights = true;
            } else {
                sawPopulatedTeamRights = true;
                assertEquals(3, teamRights.length(), "team_rights should be a 3-letter abbrev: " + teamRights);
            }
            String ovr = fields[7];
            assertFalse(ovr.isEmpty(), "every non-NHL player should have an OVR: " + row);
        }
        assertTrue(sawBlankTeamRights, "expected at least one FA-pool player with no team rights");
        assertTrue(sawPopulatedTeamRights, "expected at least one prospect with team rights");

        // Row count should equal total players minus rostered (ACTIVE/RESERVE) players.
        try (Connection connection = Database.open(save);
             var statement = connection.createStatement();
             var rs = statement.executeQuery(
                 "SELECT (SELECT COUNT(*) FROM players) - (SELECT COUNT(*) FROM roster_slots) AS expected")) {
            rs.next();
            assertEquals(rs.getInt("expected"), rows.size());
        }
    }
}
