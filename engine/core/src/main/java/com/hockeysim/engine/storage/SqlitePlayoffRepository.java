package com.hockeysim.engine.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class SqlitePlayoffRepository implements PlayoffRepository {
    private final Connection connection;
    public SqlitePlayoffRepository(Connection connection) { this.connection = connection; }

    @Override public void saveSeries(List<PlayoffSeriesRecord> series) {
        String sql = "INSERT OR IGNORE INTO playoff_series (id, season, round, conference, bracket_key, home_team_id, away_team_id, home_seed, away_seed, home_wins, away_wins, status, winner_team_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (var s : series) {
                statement.setLong(1, s.id()); statement.setInt(2, s.season()); statement.setInt(3, s.round());
                statement.setString(4, s.conference()); statement.setString(5, s.bracketKey());
                statement.setLong(6, s.homeTeamId()); statement.setLong(7, s.awayTeamId());
                statement.setInt(8, s.homeSeed()); statement.setInt(9, s.awaySeed());
                statement.setInt(10, s.homeWins()); statement.setInt(11, s.awayWins()); statement.setString(12, s.status());
                if (s.winnerTeamId() == null) statement.setNull(13, java.sql.Types.INTEGER); else statement.setLong(13, s.winnerTeamId());
                statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) { throw new StorageException("failed to save playoff series", e); }
    }

    @Override public void updateSeries(PlayoffSeriesRecord s) {
        String sql = "UPDATE playoff_series SET home_wins=?, away_wins=?, status=?, winner_team_id=? WHERE id=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, s.homeWins()); statement.setInt(2, s.awayWins()); statement.setString(3, s.status());
            if (s.winnerTeamId() == null) statement.setNull(4, java.sql.Types.INTEGER); else statement.setLong(4, s.winnerTeamId());
            statement.setLong(5, s.id()); statement.executeUpdate();
        } catch (SQLException e) { throw new StorageException("failed to update playoff series", e); }
    }

    @Override public List<PlayoffSeriesRecord> findSeason(int season) {
        List<PlayoffSeriesRecord> records = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM playoff_series WHERE season=? ORDER BY round, conference, bracket_key")) {
            statement.setInt(1, season);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    long winner = rows.getLong("winner_team_id"); Long winnerId = rows.wasNull() ? null : winner;
                    records.add(new PlayoffSeriesRecord(rows.getLong("id"), rows.getInt("season"), rows.getInt("round"),
                        rows.getString("conference"), rows.getString("bracket_key"), rows.getLong("home_team_id"),
                        rows.getLong("away_team_id"), rows.getInt("home_seed"), rows.getInt("away_seed"),
                        rows.getInt("home_wins"), rows.getInt("away_wins"), rows.getString("status"), winnerId));
                }
            }
        } catch (SQLException e) { throw new StorageException("failed to load playoff series", e); }
        return List.copyOf(records);
    }
}
