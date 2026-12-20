package com.hockeysim.cli;

import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.LeagueRecord;
import com.hockeysim.engine.storage.LeagueRepository;
import com.hockeysim.engine.storage.SqliteLeagueRepository;
import com.hockeysim.engine.storage.SqliteTeamRepository;
import com.hockeysim.engine.storage.TeamRecord;
import com.hockeysim.engine.storage.TeamRepository;
import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.Period;
import java.util.HashMap;
import java.util.Map;

// One row per non-NHL player: anyone NOT present in roster_slots (the ACTIVE/
// RESERVE NHL roster table) -- this covers both prospect_pool entries (team
// rights) and the FA pool (no team rights, prospect_pool has no row for them).
// No "find all non-roster players" method exists on PlayerRepository/
// ProspectPoolRepository as of E1, so this reads players/skater_ratings|
// goalie_ratings/player_archetypes/player_ceilings/player_projections/
// prospect_pool directly via Connection, same raw-SQL style as
// InspectRosterCommand/InspectPlayerCommand.
//
// doc 02 ("one ceiling per rating group", no single hidden-ceiling OVR exists)
// means there's no scalar hidden ceiling to read -- this reports the average
// of the 8 per-group hidden ceilings (player_ceilings) as hidden_ceiling_avg,
// a summary number for scouting/debugging use. Unlike InspectPlayerCommand,
// this command deliberately surfaces that hidden data -- the CSV is a tooling
// export, not the in-universe GM view doc 02 restricts.
public final class InspectProspectsCommand {
    private static final String SNAPSHOT_POINT = "PRESEASON";

    private InspectProspectsCommand() {}

    public static void run(Path file, Path csvOut) {
        try (Connection connection = Database.open(file)) {
            LeagueRepository leagueRepository = new SqliteLeagueRepository(connection);
            LeagueRecord league = leagueRepository.find()
                .orElseThrow(() -> new IllegalStateException("No league found in " + file));
            int season = league.startSeason();
            LocalDate asOf = league.startDate();

            TeamRepository teamRepository = new SqliteTeamRepository(connection);
            Map<Long, String> abbrevById = new HashMap<>();
            for (TeamRecord team : teamRepository.findAll()) {
                abbrevById.put(teamRepository.findIdByAbbrev(team.abbrev()), team.abbrev());
            }

            String sql = """
                SELECT p.id, p.first_name, p.last_name, p.birth_date, p.primary_position, p.nationality,
                       p.is_udfa, p.draft_year, p.draft_round, p.draft_overall_pick,
                       COALESCE(sr.ovr, gr.ovr) AS ovr,
                       pp.team_id AS rights_team_id,
                       pa.dominant, pa.dominant_weight, pa.secondary, pa.secondary_weight,
                       pc.skating, pc.puck_skills, pc.playmaking, pc.shooting, pc.hockey_sense,
                       pc.defending, pc.physical, pc.faceoffs,
                       proj.projected_potential_ovr
                FROM players p
                LEFT JOIN roster_slots rs ON rs.player_id = p.id
                LEFT JOIN skater_ratings sr ON sr.player_id = p.id AND sr.season = ? AND sr.snapshot_point = ?
                LEFT JOIN goalie_ratings gr ON gr.player_id = p.id AND gr.season = ? AND gr.snapshot_point = ?
                LEFT JOIN prospect_pool pp ON pp.player_id = p.id
                LEFT JOIN player_archetypes pa ON pa.player_id = p.id AND pa.season = ? AND pa.snapshot_point = ?
                LEFT JOIN player_ceilings pc ON pc.player_id = p.id
                LEFT JOIN player_projections proj ON proj.player_id = p.id AND proj.season = ?
                WHERE rs.player_id IS NULL
                ORDER BY p.last_name, p.first_name
                """;

            try (BufferedWriter writer = Files.newBufferedWriter(csvOut, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                writer.write(String.join(",",
                    "name", "age", "position", "team_rights", "draft_year", "draft_round", "draft_pick",
                    "ovr", "projected_potential", "hidden_ceiling_avg", "dominant_archetype",
                    "dominant_weight_pct", "secondary_archetype", "secondary_weight_pct", "nationality"));
                writer.write("\n");

                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    int i = 1;
                    statement.setInt(i++, season); statement.setString(i++, SNAPSHOT_POINT);
                    statement.setInt(i++, season); statement.setString(i++, SNAPSHOT_POINT);
                    statement.setInt(i++, season); statement.setString(i++, SNAPSHOT_POINT);
                    statement.setInt(i, season);

                    int rowCount = 0;
                    try (ResultSet rs = statement.executeQuery()) {
                        while (rs.next()) {
                            writer.write(toCsvRow(rs, asOf, abbrevById));
                            writer.write("\n");
                            rowCount++;
                        }
                    }
                    System.out.println("Wrote " + rowCount + " non-NHL players to " + csvOut.toAbsolutePath());
                }
            }
        } catch (Exception e) {
            System.err.println("Failed to inspect prospects: " + e.getMessage());
            System.exit(1);
        }
    }

    private static String toCsvRow(ResultSet rs, LocalDate asOf, Map<Long, String> abbrevById) throws Exception {
        String name = rs.getString("first_name") + " " + rs.getString("last_name");
        LocalDate birthDate = LocalDate.parse(rs.getString("birth_date"));
        int age = Period.between(birthDate, asOf).getYears();
        String position = rs.getString("primary_position");

        long rightsTeamId = rs.getLong("rights_team_id");
        String teamRights = rs.wasNull() ? "" : abbrevById.getOrDefault(rightsTeamId, "");

        boolean udfa = rs.getInt("is_udfa") != 0;
        String draftYear = "";
        String draftRound = "";
        String draftPick = "";
        if (!udfa && rs.getObject("draft_year") != null) {
            draftYear = String.valueOf(rs.getInt("draft_year"));
            draftRound = String.valueOf(rs.getInt("draft_round"));
            draftPick = String.valueOf(rs.getInt("draft_overall_pick"));
        }

        int ovr = rs.getInt("ovr");
        String ovrStr = rs.wasNull() ? "" : String.valueOf(ovr);

        int projectedPotential = rs.getInt("projected_potential_ovr");
        String projectedStr = rs.wasNull() ? "" : String.valueOf(projectedPotential);

        double ceilingAvg = (rs.getInt("skating") + rs.getInt("puck_skills") + rs.getInt("playmaking")
            + rs.getInt("shooting") + rs.getInt("hockey_sense") + rs.getInt("defending")
            + rs.getInt("physical") + rs.getInt("faceoffs")) / 8.0;
        String hiddenCeiling = String.format("%.1f", ceilingAvg);

        String dominant = rs.getString("dominant");
        double dominantWeight = rs.getDouble("dominant_weight");
        String secondary = rs.getString("secondary");
        double secondaryWeight = rs.getDouble("secondary_weight");

        return String.join(",",
            csv(name), String.valueOf(age), csv(position), csv(teamRights), draftYear, draftRound, draftPick,
            ovrStr, projectedStr, hiddenCeiling, csv(dominant == null ? "" : dominant),
            dominant == null ? "" : String.format("%.0f", dominantWeight * 100),
            csv(secondary == null ? "" : secondary),
            secondary == null ? "" : String.format("%.0f", secondaryWeight * 100),
            csv(rs.getString("nationality")));
    }

    private static String csv(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
