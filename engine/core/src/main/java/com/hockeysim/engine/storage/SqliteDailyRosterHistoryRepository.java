package com.hockeysim.engine.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class SqliteDailyRosterHistoryRepository implements DailyRosterHistoryRepository {
    private final Connection connection;
    public SqliteDailyRosterHistoryRepository(Connection connection) { this.connection = connection; }

    @Override public void save(int season, LocalDate date, String operationPoint, List<RosterCountPeak> counts) {
        String sql = "INSERT INTO daily_roster_counts (season, game_date, operation_point, team_id, active_count) VALUES (?, ?, ?, ?, ?) "
            + "ON CONFLICT(season, game_date, operation_point, team_id) DO UPDATE SET active_count=excluded.active_count";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (RosterCountPeak count : counts) {
                statement.setInt(1, season); statement.setString(2, date.toString());
                statement.setString(3, operationPoint); statement.setLong(4, count.teamId());
                statement.setInt(5, count.activeCount()); statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) { throw new StorageException("failed to save daily active roster counts", e); }
    }

    @Override public List<RosterCountPeak> findPeaks(int season) {
        String sql = "SELECT team_id, active_count, game_date, operation_point FROM ("
            + "SELECT team_id, active_count, game_date, operation_point, ROW_NUMBER() OVER "
            + "(PARTITION BY team_id ORDER BY active_count DESC, game_date, operation_point) AS rank "
            + "FROM daily_roster_counts WHERE season=?) WHERE rank=1 ORDER BY team_id";
        List<RosterCountPeak> peaks = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) peaks.add(new RosterCountPeak(rows.getLong("team_id"), rows.getInt("active_count"),
                    LocalDate.parse(rows.getString("game_date")), rows.getString("operation_point")));
            }
        } catch (SQLException e) { throw new StorageException("failed to find peak daily active rosters", e); }
        return List.copyOf(peaks);
    }

    @Override public List<RosterCountPeak> findAll(int season) {
        String sql = "SELECT team_id, active_count, game_date, operation_point FROM daily_roster_counts "
            + "WHERE season=? ORDER BY game_date, operation_point, team_id";
        List<RosterCountPeak> snapshots = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) snapshots.add(new RosterCountPeak(rows.getLong("team_id"), rows.getInt("active_count"),
                    LocalDate.parse(rows.getString("game_date")), rows.getString("operation_point")));
            }
        } catch (SQLException e) { throw new StorageException("failed to find daily active roster snapshots", e); }
        return List.copyOf(snapshots);
    }
}
