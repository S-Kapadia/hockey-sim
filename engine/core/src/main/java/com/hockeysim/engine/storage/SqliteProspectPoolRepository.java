package com.hockeysim.engine.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class SqliteProspectPoolRepository implements ProspectPoolRepository {
    private final Connection connection;

    public SqliteProspectPoolRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void add(long teamId, long playerId) {
        String sql = "INSERT INTO prospect_pool (team_id, player_id) VALUES (?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, teamId);
            statement.setLong(2, playerId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new StorageException("failed to add prospect pool entry", e);
        }
    }

    @Override
    public List<Long> findByTeam(long teamId) {
        String sql = "SELECT player_id FROM prospect_pool WHERE team_id = ?";
        List<Long> playerIds = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, teamId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    playerIds.add(resultSet.getLong("player_id"));
                }
            }
        } catch (SQLException e) {
            throw new StorageException("failed to load prospect pool for team", e);
        }
        return playerIds;
    }
}
