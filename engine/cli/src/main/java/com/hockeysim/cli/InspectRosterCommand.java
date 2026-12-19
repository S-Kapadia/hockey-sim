package com.hockeysim.cli;

import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.LeagueRecord;
import com.hockeysim.engine.storage.LeagueRepository;
import com.hockeysim.engine.storage.SqliteLeagueRepository;
import com.hockeysim.engine.storage.SqliteTeamRepository;
import com.hockeysim.engine.storage.TeamRepository;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.Period;

// Joins roster_slots against the players/skater_ratings|goalie_ratings/player_archetypes
// tables directly (there's no "find player by id" method on PlayerRepository/
// SqlitePlayerRepository as of Task C1 -- it only exposes save()), following the
// same raw-SQL-via-Connection style InspectCommand already uses.
public final class InspectRosterCommand {
    private static final String SNAPSHOT_POINT = "PRESEASON";

    private InspectRosterCommand() {}

    public static void run(Path file, String abbrev) {
        try (Connection connection = Database.open(file)) {
            LeagueRepository leagueRepository = new SqliteLeagueRepository(connection);
            LeagueRecord league = leagueRepository.find()
                .orElseThrow(() -> new IllegalStateException("No league found in " + file));
            int season = league.startSeason();
            LocalDate asOf = league.startDate();

            TeamRepository teamRepository = new SqliteTeamRepository(connection);
            long teamId = teamRepository.findIdByAbbrev(abbrev);
            var team = teamRepository.findAll().stream().filter(t -> t.abbrev().equals(abbrev)).findFirst()
                .orElseThrow();

            System.out.println(team.parodyName() + " (" + team.abbrev() + ") roster -- season " + season);
            System.out.printf(
                "%-20s %-4s %-4s %-5s %-28s %-8s%n", "Name", "Pos", "Age", "OVR", "Archetype", "Status");

            String sql = """
                SELECT p.first_name, p.last_name, p.primary_position, p.birth_date,
                       rs.roster_status,
                       COALESCE(sr.ovr, gr.ovr) AS ovr,
                       pa.dominant, pa.dominant_weight, pa.secondary, pa.secondary_weight
                FROM roster_slots rs
                JOIN players p ON p.id = rs.player_id
                LEFT JOIN skater_ratings sr
                    ON sr.player_id = p.id AND sr.season = ? AND sr.snapshot_point = ?
                LEFT JOIN goalie_ratings gr
                    ON gr.player_id = p.id AND gr.season = ? AND gr.snapshot_point = ?
                LEFT JOIN player_archetypes pa
                    ON pa.player_id = p.id AND pa.season = ? AND pa.snapshot_point = ?
                WHERE rs.team_id = ?
                ORDER BY p.primary_position, ovr DESC
                """;
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                int i = 1;
                statement.setInt(i++, season); statement.setString(i++, SNAPSHOT_POINT);
                statement.setInt(i++, season); statement.setString(i++, SNAPSHOT_POINT);
                statement.setInt(i++, season); statement.setString(i++, SNAPSHOT_POINT);
                statement.setLong(i, teamId);
                try (ResultSet rs = statement.executeQuery()) {
                    while (rs.next()) {
                        String name = rs.getString("first_name") + " " + rs.getString("last_name");
                        String position = rs.getString("primary_position");
                        LocalDate birthDate = LocalDate.parse(rs.getString("birth_date"));
                        int age = Period.between(birthDate, asOf).getYears();
                        int ovr = rs.getInt("ovr");
                        String dominant = rs.getString("dominant");
                        double dominantWeight = rs.getDouble("dominant_weight");
                        String secondary = rs.getString("secondary");
                        String archetype = secondary == null
                            ? String.format("%s (%.0f%%)", dominant, dominantWeight * 100)
                            : String.format("%s (%.0f%%) / %s", dominant, dominantWeight * 100, secondary);
                        String status = rs.getString("roster_status");
                        System.out.printf("%-20s %-4s %-4d %-5d %-28s %-8s%n", name, position, age, ovr, archetype, status);
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Failed to inspect roster: " + e.getMessage());
            System.exit(1);
        }
    }
}
