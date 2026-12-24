package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;
import java.util.Comparator;
import java.util.List;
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
        writeBatch(List.of(result));
    }

    /** Persists one same-date game batch atomically in stable game-ID order. */
    public void writeBatch(List<GameResult> results) {
        List<GameResult> ordered = results.stream().sorted(Comparator.comparingLong(GameResult::gameId)).toList();
        if (ordered.isEmpty()) return;
        if (ordered.stream().map(GameResult::gameId).distinct().count() != ordered.size()) {
            throw new IllegalArgumentException("game result batch contains duplicate game IDs");
        }
        if (ordered.stream().map(GameResult::date).distinct().count() != 1) {
            throw new IllegalArgumentException("game result batch must contain one date");
        }
        try {
            if (!connection.getAutoCommit()) {
                throw new StorageException("game result writer requires an idle connection", null);
            }
            connection.setAutoCommit(false);
            try {
                for (GameResult result : ordered) {
                    games.saveGame(new GameRecord(result.gameId(), result.date(), result.homeTeamId(), result.awayTeamId(),
                        result.homeGoals(), result.awayGoals(), result.wentToOvertime(), result.wentToShootout(),
                        result.summary().shootoutHomeGoals(), result.summary().shootoutAwayGoals()));
                    games.saveGoalEvents(result);
                    games.saveReboundEvents(result);
                    games.saveInjuryEvents(result);
                    games.saveTeamStats(result);
                    games.saveThreeStars(result);
                    playerStats.saveSkaterStats(result);
                    playerStats.saveGoalieStats(result);
                }
                connection.commit();
            } catch (RuntimeException | SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new StorageException("failed to write game result batch", e);
        }
    }
}
