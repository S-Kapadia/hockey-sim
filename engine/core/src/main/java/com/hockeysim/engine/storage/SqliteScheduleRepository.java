package com.hockeysim.engine.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class SqliteScheduleRepository implements ScheduleRepository {
    private final Connection connection;

    public SqliteScheduleRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void saveAll(List<ScheduleGameRecord> games) {
        String sql = """
            INSERT INTO schedule_games (id, season, game_date, home_team_id, away_team_id, start_slot)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET season=excluded.season, game_date=excluded.game_date,
                home_team_id=excluded.home_team_id, away_team_id=excluded.away_team_id, start_slot=excluded.start_slot
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (ScheduleGameRecord game : games) {
                statement.setLong(1, game.id());
                statement.setInt(2, game.season());
                statement.setString(3, game.date().toString());
                statement.setLong(4, game.homeTeamId());
                statement.setLong(5, game.awayTeamId());
                statement.setString(6, game.startSlot());
                statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save schedule games", e);
        }
    }

    @Override
    public void saveSeasonIfAbsent(int season, List<ScheduleGameRecord> games) {
        if (games.isEmpty() || games.stream().anyMatch(game -> game.season() != season)) {
            throw new IllegalArgumentException("schedule must contain games for the requested season");
        }
        List<ScheduleGameRecord> expected = games.stream()
            .sorted(Comparator.comparing(ScheduleGameRecord::date).thenComparingLong(ScheduleGameRecord::id)).toList();
        if (expected.stream().map(ScheduleGameRecord::id).distinct().count() != expected.size()) {
            throw new IllegalArgumentException("schedule contains duplicate game IDs");
        }
        try {
            if (!connection.getAutoCommit()) throw new StorageException("schedule save requires an idle connection", null);
            connection.setAutoCommit(false);
            try {
                List<ScheduleGameRecord> existing = findSeason(season);
                if (!existing.isEmpty()) {
                    if (!existing.equals(expected)) {
                        throw new StorageException("saved schedule differs from deterministic schedule for season " + season, null);
                    }
                } else {
                    saveAll(expected);
                }
                connection.commit();
            } catch (RuntimeException | SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new StorageException("failed to persist season schedule", e);
        }
    }

    @Override
    public List<ScheduleGameRecord> findByDate(int season, LocalDate date) {
        return query("SELECT id, season, game_date, home_team_id, away_team_id, start_slot FROM schedule_games "
            + "WHERE season = ? AND game_date = ? ORDER BY id", season, date);
    }

    @Override
    public List<ScheduleGameRecord> findSeason(int season) {
        return query("SELECT id, season, game_date, home_team_id, away_team_id, start_slot FROM schedule_games "
            + "WHERE season = ? ORDER BY game_date, id", season, null);
    }

    private List<ScheduleGameRecord> query(String sql, int season, LocalDate date) {
        List<ScheduleGameRecord> games = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            if (date != null) {
                statement.setString(2, date.toString());
            }
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    games.add(new ScheduleGameRecord(rows.getLong("id"), rows.getInt("season"),
                        LocalDate.parse(rows.getString("game_date")), rows.getLong("home_team_id"),
                        rows.getLong("away_team_id"), rows.getString("start_slot")));
                }
            }
        } catch (SQLException e) {
            throw new StorageException("failed to load schedule games", e);
        }
        return games;
    }
}
