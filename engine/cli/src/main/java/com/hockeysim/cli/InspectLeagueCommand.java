package com.hockeysim.cli;

import com.hockeysim.engine.model.GoalieTier;
import com.hockeysim.engine.model.SkaterTier;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.LeagueRecord;
import com.hockeysim.engine.storage.LeagueRepository;
import com.hockeysim.engine.storage.SqliteLeagueRepository;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

// League-wide summary: archetype mix vs doc 02's authored shares (loaded live from
// archetype_shares.toml via ArchetypeSharesParams/Task A2b, never hardcoded), an age
// pyramid in 5-year bands, and an OVR-tier distribution per team. Queries the
// players/player_archetypes/skater_ratings/goalie_ratings/roster_slots tables
// directly, matching InspectRosterCommand/InspectPlayerCommand's style -- there is
// no cross-table "league overview" repository to call instead.
public final class InspectLeagueCommand {
    private static final String SNAPSHOT_POINT = "PRESEASON";
    private static final List<String> POSITION_KEYS = List.of("C", "LW", "RW", "D", "G");

    private InspectLeagueCommand() {}

    public static void run(Path file) {
        try (Connection connection = Database.open(file)) {
            LeagueRepository leagueRepository = new SqliteLeagueRepository(connection);
            LeagueRecord league = leagueRepository.find()
                .orElseThrow(() -> new IllegalStateException("No league found in " + file));
            int season = league.startSeason();
            LocalDate asOf = league.startDate();

            Params params = ParamsLoader.load(Path.of("params"));

            System.out.println("League: " + league.name() + "  Season: " + season);
            System.out.println();
            printArchetypeMix(connection, season, params);
            System.out.println();
            printAgePyramid(connection, asOf);
            System.out.println();
            printOvrDistributionByTeam(connection, season);
        } catch (Exception e) {
            System.err.println("Failed to inspect league: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void printArchetypeMix(Connection connection, int season, Params params) throws Exception {
        System.out.println("Archetype mix (dominant share by position, actual vs. doc 02 authored):");
        String sql = """
            SELECT p.primary_position AS position, pa.dominant AS dominant, COUNT(*) AS cnt
            FROM players p
            JOIN player_archetypes pa ON pa.player_id = p.id AND pa.season = ? AND pa.snapshot_point = ?
            GROUP BY p.primary_position, pa.dominant
            """;
        Map<String, Map<String, Integer>> counts = new TreeMap<>();
        Map<String, Integer> totals = new TreeMap<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            statement.setString(2, SNAPSHOT_POINT);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    String position = rs.getString("position");
                    String dominant = rs.getString("dominant");
                    int count = rs.getInt("cnt");
                    counts.computeIfAbsent(position, k -> new TreeMap<>()).merge(dominant, count, Integer::sum);
                    totals.merge(position, count, Integer::sum);
                }
            }
        }

        for (String positionKey : POSITION_KEYS) {
            Map<String, Double> authored = params.archetypeShares().shares(positionKey);
            Map<String, Integer> actualCounts = counts.getOrDefault(positionKey, Map.of());
            int total = totals.getOrDefault(positionKey, 0);
            System.out.println("  " + positionKey + " (n=" + total + "):");
            for (var entry : authored.entrySet()) {
                int count = actualCounts.getOrDefault(entry.getKey(), 0);
                double actualPct = total == 0 ? 0.0 : (100.0 * count / total);
                System.out.printf("    %-24s actual %5.1f%%  authored %5.1f%%%n",
                    entry.getKey(), actualPct, entry.getValue());
            }
        }
    }

    private static void printAgePyramid(Connection connection, LocalDate asOf) throws Exception {
        System.out.println("Age pyramid (5-year bands, all players):");
        Map<Integer, Integer> bandCounts = new TreeMap<>();
        String sql = "SELECT birth_date FROM players";
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                LocalDate birthDate = LocalDate.parse(rs.getString("birth_date"));
                int age = Period.between(birthDate, asOf).getYears();
                int bandStart = (age / 5) * 5;
                bandCounts.merge(bandStart, 1, Integer::sum);
            }
        }
        for (var entry : bandCounts.entrySet()) {
            System.out.printf("  %2d-%2d: %d%n", entry.getKey(), entry.getKey() + 4, entry.getValue());
        }
    }

    private static void printOvrDistributionByTeam(Connection connection, int season) throws Exception {
        System.out.println("OVR tier distribution by team (rostered players):");
        String sql = """
            SELECT t.abbrev AS abbrev, p.primary_position AS position,
                   COALESCE(sr.ovr, gr.ovr) AS ovr
            FROM roster_slots rs
            JOIN teams t ON t.id = rs.team_id
            JOIN players p ON p.id = rs.player_id
            LEFT JOIN skater_ratings sr ON sr.player_id = p.id AND sr.season = ? AND sr.snapshot_point = ?
            LEFT JOIN goalie_ratings gr ON gr.player_id = p.id AND gr.season = ? AND gr.snapshot_point = ?
            ORDER BY t.abbrev
            """;
        Map<String, Map<String, Integer>> tierCountsByTeam = new TreeMap<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season); statement.setString(2, SNAPSHOT_POINT);
            statement.setInt(3, season); statement.setString(4, SNAPSHOT_POINT);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    String abbrev = rs.getString("abbrev");
                    String position = rs.getString("position");
                    int ovr = rs.getInt("ovr");
                    String tier = "G".equals(position)
                        ? GoalieTier.fromOvr(ovr).name()
                        : SkaterTier.fromOvr(ovr).name();
                    tierCountsByTeam.computeIfAbsent(abbrev, k -> new TreeMap<>()).merge(tier, 1, Integer::sum);
                }
            }
        }
        for (var teamEntry : tierCountsByTeam.entrySet()) {
            System.out.println("  " + teamEntry.getKey() + ": " + teamEntry.getValue());
        }
    }
}
