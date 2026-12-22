package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;
import java.sql.Connection;
import java.sql.SQLException;

public final class GameResultWriter {
    private final Connection connection;
    private final GameRepository games;
    private final PlayerGameStatsRepository playerStats;

    public GameResultWriter(Connection connection) {
        this(connection, new SqliteGameRepository(connection), new SqlitePlayerGameStatsRepository(connection));
    }

    public GameResultWriter(Connection connection, GameRepository games, PlayerGameStatsRepository playerStats) {
        this.connection = connection;
        this.games = games;
        this.playerStats = playerStats;
    }

    public void write(GameResult result) {
        try {
            if (!connection.getAutoCommit()) {
                throw new StorageException("game result writer requires an idle connection", null);
            }
            connection.setAutoCommit(false);
            try {
                games.saveGame(new GameRecord(result.gameId(), result.date(), result.homeTeamId(), result.awayTeamId(),
                    result.homeGoals(), result.awayGoals(), result.wentToOvertime(), result.wentToShootout(),
                    result.summary().shootoutHomeGoals(), result.summary().shootoutAwayGoals()));
                games.saveGoalEvents(result);
                games.saveReboundEvents(result);
                games.saveTeamStats(result);
                games.saveThreeStars(result);
                playerStats.saveSkaterStats(result);
                playerStats.saveGoalieStats(result);
                connection.commit();
            } catch (RuntimeException | SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new StorageException("failed to write game result", e);
        }
    }
}
