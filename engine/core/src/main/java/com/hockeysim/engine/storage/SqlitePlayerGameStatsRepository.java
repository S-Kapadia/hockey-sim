package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;
import com.hockeysim.engine.sim.GoalieGameStats;
import com.hockeysim.engine.sim.SkaterGameStats;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public final class SqlitePlayerGameStatsRepository implements PlayerGameStatsRepository {
    private final Connection connection;

    public SqlitePlayerGameStatsRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void saveSkaterStats(GameResult result) {
        String sql = """
            INSERT INTO skater_game_stats (game_id, team_id, player_id, goals, primary_assists, secondary_assists,
                shots, missed_shots, blocked_shots, plus_minus, total_toi_seconds, ev_toi_seconds, pp_toi_seconds,
                sh_toi_seconds, shifts, hits, hits_taken, blocks, takeaways, giveaways, penalty_minutes,
                penalties_taken, penalties_drawn, shootout_attempts, shootout_goals)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(game_id, player_id) DO UPDATE SET team_id=excluded.team_id, goals=excluded.goals,
            primary_assists=excluded.primary_assists, secondary_assists=excluded.secondary_assists, shots=excluded.shots,
            missed_shots=excluded.missed_shots, blocked_shots=excluded.blocked_shots, plus_minus=excluded.plus_minus,
            total_toi_seconds=excluded.total_toi_seconds, ev_toi_seconds=excluded.ev_toi_seconds,
            pp_toi_seconds=excluded.pp_toi_seconds, sh_toi_seconds=excluded.sh_toi_seconds, shifts=excluded.shifts,
            hits=excluded.hits, hits_taken=excluded.hits_taken, blocks=excluded.blocks, takeaways=excluded.takeaways,
            giveaways=excluded.giveaways, penalty_minutes=excluded.penalty_minutes, penalties_taken=excluded.penalties_taken,
            penalties_drawn=excluded.penalties_drawn, shootout_attempts=excluded.shootout_attempts,
            shootout_goals=excluded.shootout_goals
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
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
                statement.setInt(i, stat.shootoutGoals()); statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save skater game stats", e);
        }
    }

    @Override
    public void saveGoalieStats(GameResult result) {
        String sql = """
            INSERT INTO goalie_game_stats (game_id, team_id, player_id, started, toi_seconds, shots_against, saves,
                goals_against, expected_goals_against, rebounds_allowed, shutouts, shootout_attempts_against,
                shootout_saves) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(game_id, player_id) DO UPDATE SET team_id=excluded.team_id, started=excluded.started,
            toi_seconds=excluded.toi_seconds, shots_against=excluded.shots_against, saves=excluded.saves,
            goals_against=excluded.goals_against, expected_goals_against=excluded.expected_goals_against,
            rebounds_allowed=excluded.rebounds_allowed, shutouts=excluded.shutouts,
            shootout_attempts_against=excluded.shootout_attempts_against, shootout_saves=excluded.shootout_saves
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (GoalieGameStats stat : result.goalieStats()) {
                statement.setLong(1, result.gameId()); statement.setLong(2, stat.teamId());
                statement.setLong(3, stat.playerId()); statement.setInt(4, stat.started() ? 1 : 0);
                statement.setInt(5, stat.toiSeconds()); statement.setInt(6, stat.shotsAgainst());
                statement.setInt(7, stat.saves()); statement.setInt(8, stat.goalsAgainst());
                statement.setDouble(9, stat.expectedGoalsAgainst()); statement.setInt(10, stat.reboundsAllowed());
                statement.setInt(11, stat.shutouts()); statement.setInt(12, stat.shootoutAttemptsAgainst());
                statement.setInt(13, stat.shootoutSaves()); statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save goalie game stats", e);
        }
    }
}
