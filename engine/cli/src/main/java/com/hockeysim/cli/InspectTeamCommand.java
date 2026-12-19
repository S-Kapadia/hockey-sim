package com.hockeysim.cli;

import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.RosterSlotRepository;
import com.hockeysim.engine.storage.SqliteRosterSlotRepository;
import com.hockeysim.engine.storage.SqliteTeamRepository;
import com.hockeysim.engine.storage.TeamRepository;
import java.nio.file.Path;
import java.sql.Connection;

public final class InspectTeamCommand {
    private InspectTeamCommand() {}

    public static void run(Path file, String abbrev) {
        try (Connection connection = Database.open(file)) {
            TeamRepository teamRepository = new SqliteTeamRepository(connection);
            long teamId = teamRepository.findIdByAbbrev(abbrev);
            var team = teamRepository.findAll().stream().filter(t -> t.abbrev().equals(abbrev)).findFirst()
                .orElseThrow();
            RosterSlotRepository rosterSlotRepository = new SqliteRosterSlotRepository(connection);
            var roster = rosterSlotRepository.findByTeam(teamId);

            System.out.println(team.parodyName() + " (" + team.abbrev() + ") -- " + team.conference()
                + " / " + team.division());
            System.out.println("Roster size: " + roster.size());
        } catch (Exception e) {
            System.err.println("Failed to inspect team: " + e.getMessage());
            System.exit(1);
        }
    }
}
