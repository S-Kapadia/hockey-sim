package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;
import java.util.Comparator;
import java.util.List;
import java.sql.Connection;
import java.sql.SQLException;

public final class GameResultWriter implements com.hockeysim.engine.ops.GameResultBatchWriter {
    private final Connection connection;
    private final GameRepository games;
    private final PlayerGameStatsRepository playerStats;
    private long persistenceNanos;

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
    @Override public void writeBatch(List<GameResult> results) {
        List<GameResult> ordered = results.stream().sorted(Comparator.comparingLong(GameResult::gameId)).toList();
        if (ordered.isEmpty()) return;
        if (ordered.stream().map(GameResult::gameId).distinct().count() != ordered.size()) {
            throw new IllegalArgumentException("game result batch contains duplicate game IDs");
        }
        if (ordered.stream().map(GameResult::date).distinct().count() != 1) {
            throw new IllegalArgumentException("game result batch must contain one date");
        }
        long started = System.nanoTime();
        boolean ownsTransaction = false;
        try {
            ownsTransaction = connection.getAutoCommit();
            if (ownsTransaction) connection.setAutoCommit(false);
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
                if (ownsTransaction) connection.commit();
            } catch (RuntimeException | SQLException e) {
                if (ownsTransaction) connection.rollback();
                throw e;
            } finally {
                if (ownsTransaction) connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new StorageException("failed to write game result batch", e);
        } finally {
            persistenceNanos += System.nanoTime() - started;
        }
    }

    @Override
    public List<GameResult> runDate(Runnable beforeGames, java.util.function.Supplier<List<GameResult>> simulate,
            java.util.function.Consumer<List<GameResult>> afterGames) {
        try {
            if (!connection.getAutoCommit()) throw new StorageException("date transaction already active", null);
            connection.setAutoCommit(false);
            try {
                beforeGames.run();
                List<GameResult> results = List.copyOf(simulate.get());
                writeBatch(results);
                afterGames.accept(results);
                connection.commit();
                return results;
            } catch (RuntimeException | SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new StorageException("failed to process date transaction", e);
        }
    }

    @Override public double persistenceSeconds() { return persistenceNanos / 1_000_000_000.0; }
}
