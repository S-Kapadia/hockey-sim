package com.hockeysim.engine.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class SqliteScheduleRepository implements ScheduleRepository {
    private final Connection connection;

    public SqliteScheduleRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void saveAll(List<ScheduleGameRecord> games) {
        String sql = """
            INSERT INTO schedule_games (id, season, game_date, home_team_id, away_team_id, start_slot, phase, series_id, series_game_number)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET season=excluded.season, game_date=excluded.game_date,
                home_team_id=excluded.home_team_id, away_team_id=excluded.away_team_id, start_slot=excluded.start_slot,
                phase=excluded.phase, series_id=excluded.series_id, series_game_number=excluded.series_game_number
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (ScheduleGameRecord game : games) {
                statement.setLong(1, game.id());
                statement.setInt(2, game.season());
                statement.setString(3, game.date().toString());
                statement.setLong(4, game.homeTeamId());
                statement.setLong(5, game.awayTeamId());
                statement.setString(6, game.startSlot());
                statement.setString(7, game.phase());
                if (game.seriesId() == null) statement.setNull(8, java.sql.Types.INTEGER); else statement.setLong(8, game.seriesId());
                statement.setInt(9, game.seriesGameNumber());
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
                List<ScheduleGameRecord> existing = findSeasonByPhase(season, "REGULAR_SEASON");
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
        return query("SELECT id, season, game_date, home_team_id, away_team_id, start_slot, phase, series_id, series_game_number FROM schedule_games "
            + "WHERE season = ? AND game_date = ? ORDER BY id", season, date);
    }

    @Override
    public List<ScheduleGameRecord> findSeason(int season) {
        return query("SELECT id, season, game_date, home_team_id, away_team_id, start_slot, phase, series_id, series_game_number FROM schedule_games "
            + "WHERE season = ? ORDER BY game_date, id", season, null);
    }

    @Override public Optional<ScheduleGameRecord> findGame(long gameId) {
        String sql = "SELECT id, season, game_date, home_team_id, away_team_id, start_slot, phase, series_id, series_game_number "
            + "FROM schedule_games WHERE id=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, gameId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return Optional.empty();
                long rawSeriesId = row.getLong("series_id");
                Long seriesId = row.wasNull() ? null : rawSeriesId;
                return Optional.of(new ScheduleGameRecord(row.getLong("id"), row.getInt("season"),
                    LocalDate.parse(row.getString("game_date")), row.getLong("home_team_id"),
                    row.getLong("away_team_id"), row.getString("start_slot"), row.getString("phase"),
                    seriesId, row.getInt("series_game_number")));
            }
        } catch (SQLException e) { throw new StorageException("failed to load scheduled game", e); }
    }

    @Override public List<ScheduleGameRecord> findSeasonByPhase(int season, String phase) {
        return query("SELECT id, season, game_date, home_team_id, away_team_id, start_slot, phase, series_id, series_game_number FROM schedule_games "
            + "WHERE season = ? AND phase=? ORDER BY game_date, id", season, null, phase);
    }

    private List<ScheduleGameRecord> query(String sql, int season, LocalDate date) {
        return query(sql, season, date, null);
    }

    private List<ScheduleGameRecord> query(String sql, int season, LocalDate date, String phase) {
        List<ScheduleGameRecord> games = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            if (date != null) {
                statement.setString(2, date.toString());
            }
            if (phase != null) statement.setString(2, phase);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    long seriesValue = rows.getLong("series_id");
                    Long seriesId = rows.wasNull() ? null : seriesValue;
                    games.add(new ScheduleGameRecord(rows.getLong("id"), rows.getInt("season"),
                        LocalDate.parse(rows.getString("game_date")), rows.getLong("home_team_id"),
                        rows.getLong("away_team_id"), rows.getString("start_slot"), rows.getString("phase"),
                        seriesId, rows.getInt("series_game_number")));
                }
            }
        } catch (SQLException e) {
            throw new StorageException("failed to load schedule games", e);
        }
        return games;
    }
}
