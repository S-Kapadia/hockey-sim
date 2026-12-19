package com.hockeysim.engine.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class SqliteRivalryRepository implements RivalryRepository {
    private final Connection connection;

    public SqliteRivalryRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void saveAll(List<RivalryRecord> rivalries) {
        String sql = "INSERT INTO rivalries (team_a_id, team_b_id, strength, label) VALUES (?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (RivalryRecord rivalry : rivalries) {
                statement.setLong(1, rivalry.teamAId());
                statement.setLong(2, rivalry.teamBId());
                statement.setInt(3, rivalry.strength());
                statement.setString(4, rivalry.label());
                statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save rivalries", e);
        }
    }

    @Override
    public List<RivalryRecord> findAll() {
        String sql = "SELECT team_a_id, team_b_id, strength, label FROM rivalries";
        List<RivalryRecord> rivalries = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rivalries.add(new RivalryRecord(
                    resultSet.getLong("team_a_id"), resultSet.getLong("team_b_id"),
                    resultSet.getInt("strength"), resultSet.getString("label")));
            }
        } catch (SQLException e) {
            throw new StorageException("failed to load rivalries", e);
        }
        return rivalries;
    }
}
