package com.hockeysim.cli;

import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.LeagueRecord;
import com.hockeysim.engine.storage.LeagueRepository;
import com.hockeysim.engine.storage.SqliteLeagueRepository;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.time.LocalDate;
import java.time.Period;

// Full player view queried directly against players/skater_ratings|goalie_ratings/
// player_archetypes/player_traits/skater_tendencies|goalie_tendencies/
// player_projections -- same reasoning as InspectRosterCommand: PlayerRepository
// (Task C1) exposes only save(), no find-by-id. Deliberately reads
// player_projections.projected_potential_ovr rather than player_ceilings: doc 02
// says the hidden per-group ceilings stay hidden until retirement, so this command
// never touches that table.
public final class InspectPlayerCommand {
    private static final String SNAPSHOT_POINT = "PRESEASON";

    private InspectPlayerCommand() {}

    public static void run(Path file, long id) {
        try (Connection connection = Database.open(file)) {
            LeagueRepository leagueRepository = new SqliteLeagueRepository(connection);
            LeagueRecord league = leagueRepository.find()
                .orElseThrow(() -> new IllegalStateException("No league found in " + file));
            int season = league.startSeason();
            LocalDate asOf = league.startDate();

            String playerSql = """
                SELECT first_name, last_name, nationality, birth_date, birthplace_city, birthplace_region,
                       height_cm, weight_kg, handedness, primary_position, secondary_position,
                       secondary_position_familiarity, preferred_jersey_number, is_udfa, draft_year,
                       draft_round, draft_overall_pick
                FROM players WHERE id = ?
                """;
            String position;
            try (PreparedStatement statement = connection.prepareStatement(playerSql)) {
                statement.setLong(1, id);
                try (ResultSet rs = statement.executeQuery()) {
                    if (!rs.next()) {
                        System.err.println("No such player: " + id);
                        System.exit(1);
                        return;
                    }
                    position = rs.getString("primary_position");
                    LocalDate birthDate = LocalDate.parse(rs.getString("birth_date"));
                    int age = Period.between(birthDate, asOf).getYears();
                    System.out.println(rs.getString("first_name") + " " + rs.getString("last_name")
                        + " (#" + rs.getInt("preferred_jersey_number") + ") -- " + position
                        + (rs.getString("secondary_position") == null ? "" : "/" + rs.getString("secondary_position")));
                    System.out.println("Age: " + age + "  Born: " + birthDate + " in " + rs.getString("birthplace_city")
                        + ", " + rs.getString("birthplace_region") + " (" + rs.getString("nationality") + ")");
                    System.out.println("Height: " + rs.getInt("height_cm") + "cm  Weight: " + rs.getInt("weight_kg")
                        + "kg  Handedness: " + rs.getString("handedness"));
                    boolean udfa = rs.getInt("is_udfa") != 0;
                    if (udfa) {
                        System.out.println("Draft: undrafted free agent");
                    } else if (rs.getObject("draft_year") != null) {
                        System.out.println("Draft: " + rs.getInt("draft_year") + " round " + rs.getInt("draft_round")
                            + ", overall pick " + rs.getInt("draft_overall_pick"));
                    }
                }
            }

            boolean isGoalie = "G".equals(position);
            System.out.println();
            if (isGoalie) {
                printGoalie(connection, id, season);
            } else {
                printSkater(connection, id, season);
            }

            printArchetype(connection, id, season);
            printTraits(connection, id, season);
            if (isGoalie) {
                printTable(connection, id, season,
                    "SELECT depth, puck_playing FROM goalie_tendencies WHERE player_id = ? AND season = ? AND snapshot_point = ?",
                    "Tendencies");
            } else {
                printTable(connection, id, season,
                    "SELECT shoot_vs_pass, activation, physical_play FROM skater_tendencies "
                        + "WHERE player_id = ? AND season = ? AND snapshot_point = ?",
                    "Tendencies");
            }

            String projectionSql =
                "SELECT projected_potential_ovr FROM player_projections WHERE player_id = ? AND season = ?";
            try (PreparedStatement statement = connection.prepareStatement(projectionSql)) {
                statement.setLong(1, id);
                statement.setInt(2, season);
                try (ResultSet rs = statement.executeQuery()) {
                    if (rs.next()) {
                        System.out.println();
                        System.out.println("Projected potential OVR: " + rs.getInt("projected_potential_ovr"));
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Failed to inspect player: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void printSkater(Connection connection, long id, int season) throws Exception {
        printTable(connection, id, season,
            "SELECT top_speed, acceleration, agility, balance, stamina, stickhandling, puck_protection, hand_eye, "
                + "passing_accuracy, vision, wrist_shot_accuracy, release, slap_shot_power, slap_shot_accuracy, "
                + "offensive_awareness, defensive_positioning, poise, stick_checking, shot_blocking, gap_control, "
                + "strength, body_checking, fighting, faceoffs, ovr "
                + "FROM skater_ratings WHERE player_id = ? AND season = ? AND snapshot_point = ?",
            "Ratings");
        printTable(connection, id, season,
            "SELECT transition, shot_generation, finishing, playmaking, shot_suppression, shot_blocking_composite, "
                + "physical_composite, possession "
                + "FROM skater_ratings WHERE player_id = ? AND season = ? AND snapshot_point = ?",
            "Composites");
    }

    private static void printGoalie(Connection connection, long id, int season) throws Exception {
        printTable(connection, id, season,
            "SELECT angles, tracking, glove_high, glove_low, blocker_high, blocker_low, five_hole, "
                + "lateral_movement, recovery, rebound_control, puck_handling, breakaways, stamina, poise, ovr "
                + "FROM goalie_ratings WHERE player_id = ? AND season = ? AND snapshot_point = ?",
            "Ratings");
        printTable(connection, id, season,
            "SELECT high_danger_saving, perimeter_saving, rebound_control_composite, breakaway_composite, "
                + "puck_play, workload, composure "
                + "FROM goalie_ratings WHERE player_id = ? AND season = ? AND snapshot_point = ?",
            "Composites");
    }

    private static void printArchetype(Connection connection, long id, int season) throws Exception {
        String sql = "SELECT dominant, dominant_weight, secondary, secondary_weight FROM player_archetypes "
            + "WHERE player_id = ? AND season = ? AND snapshot_point = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            statement.setInt(2, season);
            statement.setString(3, SNAPSHOT_POINT);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    String secondary = rs.getString("secondary");
                    System.out.println("Archetype: " + rs.getString("dominant") + " ("
                        + String.format("%.0f%%", rs.getDouble("dominant_weight") * 100) + ")"
                        + (secondary == null ? "" : " / " + secondary + " ("
                            + String.format("%.0f%%", rs.getDouble("secondary_weight") * 100) + ")"));
                }
            }
        }
    }

    private static void printTraits(Connection connection, long id, int season) throws Exception {
        printTable(connection, id, season,
            "SELECT clutch, consistency, injury_prone, leadership, work_ethic, temperament, adaptability, "
                + "loyalty, greed, spotlight_comfort "
                + "FROM player_traits WHERE player_id = ? AND season = ? AND snapshot_point = ?",
            "Traits");
    }

    private static void printTable(Connection connection, long id, int season, String sql, String label)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            statement.setInt(2, season);
            statement.setString(3, SNAPSHOT_POINT);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return;
                }
                ResultSetMetaData meta = rs.getMetaData();
                System.out.println(label + ":");
                for (int col = 1; col <= meta.getColumnCount(); col++) {
                    System.out.println("  " + meta.getColumnName(col) + ": " + rs.getObject(col));
                }
            }
        }
    }
}
