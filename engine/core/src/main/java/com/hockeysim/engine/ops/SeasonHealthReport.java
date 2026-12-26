package com.hockeysim.engine.ops;

import java.util.List;
import com.hockeysim.engine.storage.PlayoffSeriesRecord;
import com.hockeysim.engine.storage.GoalieSeasonLeaderRecord;

/** Stable, machine-readable checks for a persisted season. */
public record SeasonHealthReport(int season, List<Check> checks, List<TeamStanding> standings,
        List<PlayoffSeriesRecord> playoffSeries,
        java.util.Map<Long, Integer> goalieStartsByPlayer, java.util.Map<Long, Integer> goalieStartsByTeam,
        int regularGames, int playoffGames, int completedSeries, int totalSeries, int injuries,
        int irPlacements, int activeIr, int emergencySignings, int goalieStarts,
        java.util.Map<Long, Integer> irPlacementsByTeam, java.util.Map<Long, Integer> activeIrByTeam,
        List<GoalieSeasonLeaderRecord> topGoalies, List<String> warnings) {
    public SeasonHealthReport {
        checks = List.copyOf(checks);
        standings = List.copyOf(standings);
        playoffSeries = List.copyOf(playoffSeries);
        goalieStartsByPlayer = java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(goalieStartsByPlayer));
        goalieStartsByTeam = java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(goalieStartsByTeam));
        irPlacementsByTeam = java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(irPlacementsByTeam));
        activeIrByTeam = java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(activeIrByTeam));
        topGoalies = List.copyOf(topGoalies);
        warnings = List.copyOf(warnings);
    }
    public boolean healthy() { return checks.stream().allMatch(Check::passed); }
    public record Check(String name, boolean passed, String details) {}

    public String toJson() {
        StringBuilder out = new StringBuilder("{\"season\":").append(season)
            .append(",\"healthy\":").append(healthy()).append(",\"checks\":[");
        for (int i = 0; i < checks.size(); i++) {
            if (i > 0) out.append(',');
            Check check = checks.get(i);
            out.append("{\"name\":\"").append(escape(check.name())).append("\",\"passed\":")
                .append(check.passed()).append(",\"details\":\"").append(escape(check.details())).append("\"}");
        }
        out.append("],\"warnings\":[");
        for (int i = 0; i < warnings.size(); i++) {
            if (i > 0) out.append(',');
            out.append('\"').append(escape(warnings.get(i))).append('\"');
        }
        out.append("],\"counts\":{\"regular_games\":").append(regularGames)
            .append(",\"playoff_games\":").append(playoffGames).append(",\"series_completed\":")
            .append(completedSeries).append(",\"series_total\":").append(totalSeries)
            .append(",\"injuries\":").append(injuries).append(",\"ir_placements\":").append(irPlacements)
            .append(",\"active_ir\":").append(activeIr)
            .append(",\"emergency_signings\":").append(emergencySignings)
            .append(",\"goalie_starts\":").append(goalieStarts).append("},\"standings\":[");
        for (int i = 0; i < standings.size(); i++) {
            if (i > 0) out.append(',');
            TeamStanding row = standings.get(i);
            out.append("{\"team_id\":").append(row.teamId()).append(",\"gp\":").append(row.gamesPlayed())
                .append(",\"record\":\"").append(row.record()).append("\",\"points\":").append(row.points())
                .append(",\"gf\":").append(row.goalsFor()).append(",\"ga\":").append(row.goalsAgainst()).append('}');
        }
        out.append("],\"playoff_series\":[");
        for (int i = 0; i < playoffSeries.size(); i++) {
            if (i > 0) out.append(',');
            PlayoffSeriesRecord row = playoffSeries.get(i);
            out.append("{\"round\":").append(row.round()).append(",\"conference\":\"")
                .append(escape(row.conference())).append("\",\"bracket\":\"").append(escape(row.bracketKey()))
                .append("\",\"home_team_id\":").append(row.homeTeamId()).append(",\"away_team_id\":")
                .append(row.awayTeamId()).append(",\"home_seed\":").append(row.homeSeed())
                .append(",\"away_seed\":").append(row.awaySeed()).append(",\"home_wins\":").append(row.homeWins())
                .append(",\"away_wins\":").append(row.awayWins()).append(",\"winner_team_id\":")
                .append(row.winnerTeamId() == null ? "null" : row.winnerTeamId()).append('}');
        }
        out.append("],\"goalie_starts_by_team\":{");
        int teamStartIndex = 0;
        for (var entry : goalieStartsByTeam.entrySet()) {
            if (teamStartIndex++ > 0) out.append(',');
            out.append('\"').append(entry.getKey()).append("\":").append(entry.getValue());
        }
        out.append("},\"goalie_starts_by_player\":[");
        int goalieIndex = 0;
        for (var entry : goalieStartsByPlayer.entrySet()) {
            if (goalieIndex++ > 0) out.append(',');
            out.append("{\"player_id\":").append(entry.getKey()).append(",\"starts\":").append(entry.getValue()).append('}');
        }
        out.append("],\"ir_placements_by_team\":{");
        int irIndex = 0;
        for (var entry : irPlacementsByTeam.entrySet()) {
            if (irIndex++ > 0) out.append(',');
            out.append('\"').append(entry.getKey()).append("\":").append(entry.getValue());
        }
        out.append("},\"active_ir_by_team\":{");
        int activeIrIndex = 0;
        for (var entry : activeIrByTeam.entrySet()) {
            if (activeIrIndex++ > 0) out.append(',');
            out.append('\"').append(entry.getKey()).append("\":").append(entry.getValue());
        }
        out.append("},\"top_goalies\":[");
        for (int i = 0; i < topGoalies.size(); i++) {
            if (i > 0) out.append(',');
            GoalieSeasonLeaderRecord goalie = topGoalies.get(i);
            out.append("{\"player_id\":").append(goalie.playerId()).append(",\"team_id\":")
                .append(goalie.teamId()).append(",\"starts\":").append(goalie.starts())
                .append(",\"back_to_back_starts\":").append(goalie.backToBackStarts())
                .append(",\"saves\":").append(goalie.saves()).append(",\"shots_against\":")
                .append(goalie.shotsAgainst()).append(",\"save_percentage\":")
                .append(String.format(java.util.Locale.ROOT, "%.6f", goalie.savePercentage())).append('}');
        }
        return out.append("]}").toString();
    }
    private static String escape(String value) { return value.replace("\\", "\\\\").replace("\"", "\\\""); }
}
