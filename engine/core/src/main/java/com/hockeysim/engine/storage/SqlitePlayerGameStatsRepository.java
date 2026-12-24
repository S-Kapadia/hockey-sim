package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;
import com.hockeysim.engine.sim.GoalieGameStats;
import com.hockeysim.engine.sim.SkaterGameStats;
import com.hockeysim.engine.sim.SkaterGameComponents;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public final class SqlitePlayerGameStatsRepository implements PlayerGameStatsRepository {
    private final Connection connection;
    private final java.util.Map<String, PreparedStatement> writeStatements = new java.util.HashMap<>();

    public SqlitePlayerGameStatsRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void saveSkaterStats(GameResult result) {
        String columns = "game_id, team_id, player_id, goals, primary_assists, secondary_assists, shots, missed_shots, "
            + "blocked_shots, plus_minus, total_toi_seconds, ev_toi_seconds, pp_toi_seconds, sh_toi_seconds, shifts, "
            + "hits, hits_taken, blocks, takeaways, giveaways, penalty_minutes, penalties_taken, penalties_drawn, "
            + "shootout_attempts, shootout_goals, power_play_goals, power_play_assists, short_handed_goals, "
            + "short_handed_assists, game_winning_goals, overtime_goals, empty_net_goals, game_tying_goals, "
            + "go_ahead_goals, third_period_goals, individual_xg, goals_by_type_json, shots_by_type_json, "
            + "five_on_five_attempts_for, five_on_five_attempts_against, five_on_five_shots_for, "
            + "five_on_five_shots_against, five_on_five_xg_for, five_on_five_xg_against, five_on_five_goals_for, "
            + "five_on_five_goals_against, offensive_zone_starts, defensive_zone_starts, neutral_zone_starts, "
            + "offensive_faceoffs_won, offensive_faceoffs_lost, defensive_faceoffs_won, defensive_faceoffs_lost, "
            + "neutral_faceoffs_won, neutral_faceoffs_lost";
        String sql = insertSql("skater_game_stats", columns, 55);
        try {
            PreparedStatement statement = writeStatement(sql);
            for (SkaterGameStats stat : result.skaterStats()) {
                int i = 1;
                statement.setLong(i++, result.gameId()); statement.setLong(i++, stat.teamId());
                statement.setLong(i++, stat.playerId()); statement.setInt(i++, stat.goals());
                statement.setInt(i++, stat.primaryAssists()); statement.setInt(i++, stat.secondaryAssists());
                statement.setInt(i++, stat.shots()); statement.setInt(i++, stat.missedShots());
                statement.setInt(i++, stat.blockedShots()); statement.setInt(i++, stat.plusMinus());
                statement.setInt(i++, stat.totalToiSeconds()); statement.setInt(i++, stat.evToiSeconds());
                statement.setInt(i++, stat.ppToiSeconds()); statement.setInt(i++, stat.shToiSeconds());
                statement.setInt(i++, stat.shifts()); statement.setInt(i++, stat.hits());
                statement.setInt(i++, stat.hitsTaken()); statement.setInt(i++, stat.blocks());
                statement.setInt(i++, stat.takeaways()); statement.setInt(i++, stat.giveaways());
                statement.setInt(i++, stat.penaltyMinutes()); statement.setInt(i++, stat.penaltiesTaken());
                statement.setInt(i++, stat.penaltiesDrawn()); statement.setInt(i++, stat.shootoutAttempts());
                statement.setInt(i++, stat.shootoutGoals());
                SkaterGameComponents c = stat.components();
                statement.setInt(i++, c.powerPlayGoals()); statement.setInt(i++, c.powerPlayAssists());
                statement.setInt(i++, c.shortHandedGoals()); statement.setInt(i++, c.shortHandedAssists());
                statement.setInt(i++, c.gameWinningGoals()); statement.setInt(i++, c.overtimeGoals());
                statement.setInt(i++, c.emptyNetGoals()); statement.setInt(i++, c.gameTyingGoals());
                statement.setInt(i++, c.goAheadGoals()); statement.setInt(i++, c.thirdPeriodGoals());
                statement.setDouble(i++, c.individualXg()); statement.setString(i++, integerMapJson(c.goalsByShotType()));
                statement.setString(i++, integerMapJson(c.shotsByShotType()));
                statement.setInt(i++, c.fiveOnFiveAttemptsFor()); statement.setInt(i++, c.fiveOnFiveAttemptsAgainst());
                statement.setInt(i++, c.fiveOnFiveShotsFor()); statement.setInt(i++, c.fiveOnFiveShotsAgainst());
                statement.setDouble(i++, c.fiveOnFiveXgFor()); statement.setDouble(i++, c.fiveOnFiveXgAgainst());
                statement.setInt(i++, c.fiveOnFiveGoalsFor()); statement.setInt(i++, c.fiveOnFiveGoalsAgainst());
                statement.setInt(i++, c.offensiveZoneStarts()); statement.setInt(i++, c.defensiveZoneStarts());
                statement.setInt(i++, c.neutralZoneStarts()); statement.setInt(i++, c.offensiveFaceoffsWon());
                statement.setInt(i++, c.offensiveFaceoffsLost()); statement.setInt(i++, c.defensiveFaceoffsWon());
                statement.setInt(i++, c.defensiveFaceoffsLost()); statement.setInt(i++, c.neutralFaceoffsWon());
                statement.setInt(i, c.neutralFaceoffsLost()); statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save skater game stats", e);
        }
    }

    @Override
    public void saveGoalieStats(GameResult result) {
        String columns = "game_id, team_id, player_id, started, toi_seconds, shots_against, saves, goals_against, "
            + "expected_goals_against, rebounds_allowed, shutouts, shootout_attempts_against, shootout_saves, "
            + "wins, losses, overtime_losses, saves_by_danger_json, shots_by_danger_json, saves_by_zone_json, shots_by_zone_json";
        String sql = insertSql("goalie_game_stats", columns, 20);
        try {
            PreparedStatement statement = writeStatement(sql);
            for (GoalieGameStats stat : result.goalieStats()) {
                statement.setLong(1, result.gameId()); statement.setLong(2, stat.teamId());
                statement.setLong(3, stat.playerId()); statement.setInt(4, stat.started() ? 1 : 0);
                statement.setInt(5, stat.toiSeconds()); statement.setInt(6, stat.shotsAgainst());
                statement.setInt(7, stat.saves()); statement.setInt(8, stat.goalsAgainst());
                statement.setDouble(9, stat.expectedGoalsAgainst()); statement.setInt(10, stat.reboundsAllowed());
                statement.setInt(11, stat.shutouts()); statement.setInt(12, stat.shootoutAttemptsAgainst());
                statement.setInt(13, stat.shootoutSaves());
                var c = stat.components();
                statement.setInt(14, c.wins()); statement.setInt(15, c.losses()); statement.setInt(16, c.overtimeLosses());
                statement.setString(17, integerMapJson(c.savesByDangerTier())); statement.setString(18, integerMapJson(c.shotsByDangerTier()));
                statement.setString(19, integerMapJson(c.savesByZone())); statement.setString(20, integerMapJson(c.shotsByZone()));
                statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save goalie game stats", e);
        }
    }

    private static String insertSql(String table, String columns, int count) {
        return "INSERT OR REPLACE INTO " + table + " (" + columns + ") VALUES ("
            + String.join(", ", java.util.Collections.nCopies(count, "?")) + ")";
    }
    private static String integerMapJson(java.util.Map<String, Integer> values) {
        return new java.util.TreeMap<>(values).entrySet().stream()
            .map(e -> "\"" + e.getKey().replace("\\", "\\\\").replace("\"", "\\\"") + "\":" + e.getValue())
            .collect(java.util.stream.Collectors.joining(",", "{", "}"));
    }

    private PreparedStatement writeStatement(String sql) throws SQLException {
        PreparedStatement statement = writeStatements.get(sql);
        if (statement == null || statement.isClosed()) {
            statement = connection.prepareStatement(sql);
            writeStatements.put(sql, statement);
        }
        return statement;
    }
}
