package com.hockeysim.engine.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class SqliteTeamRepository implements TeamRepository {
    private final Connection connection;

    public SqliteTeamRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void saveAll(List<TeamRecord> teams) {
        String sql = "INSERT INTO teams (abbrev, parody_name, conference, division) VALUES (?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (TeamRecord team : teams) {
                statement.setString(1, team.abbrev());
                statement.setString(2, team.parodyName());
                statement.setString(3, team.conference());
                statement.setString(4, team.division());
                statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save teams", e);
        }
    }

    @Override
    public long findIdByAbbrev(String abbrev) {
        String sql = "SELECT id FROM teams WHERE abbrev = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, abbrev);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new StorageException("no team with abbrev " + abbrev, null);
                }
                return resultSet.getLong("id");
            }
        } catch (SQLException e) {
            throw new StorageException("failed to find team by abbrev", e);
        }
    }

    @Override
    public List<TeamRecord> findAll() {
        String sql = "SELECT abbrev, parody_name, conference, division FROM teams ORDER BY abbrev";
        List<TeamRecord> teams = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                teams.add(new TeamRecord(
                    resultSet.getString("abbrev"), resultSet.getString("parody_name"),
                    resultSet.getString("conference"), resultSet.getString("division")));
            }
        } catch (SQLException e) {
            throw new StorageException("failed to load teams", e);
        }
        return teams;
    }

    @Override public List<TeamScheduleRecord> findAllScheduleData() {
        List<TeamScheduleRecord> teams = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, conference, division FROM teams ORDER BY id");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) teams.add(new TeamScheduleRecord(
                rows.getLong("id"), rows.getString("conference"), rows.getString("division")));
        } catch (SQLException e) { throw new StorageException("failed to load team schedule data", e); }
        return List.copyOf(teams);
    }

    @Override public List<Long> findAllIds() {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("SELECT id FROM teams ORDER BY id");
                ResultSet rows = statement.executeQuery()) {
            while (rows.next()) ids.add(rows.getLong(1));
        } catch (SQLException e) { throw new StorageException("failed to load team ids", e); }
        return List.copyOf(ids);
    }

    @Override public List<TeamDisplayRecord> findAllDisplayData() {
        List<TeamDisplayRecord> teams = new ArrayList<>();
        String sql = "SELECT id, abbrev, parody_name, conference, division FROM teams ORDER BY abbrev, id";
        try (PreparedStatement statement = connection.prepareStatement(sql); ResultSet rows = statement.executeQuery()) {
            while (rows.next()) teams.add(new TeamDisplayRecord(rows.getLong("id"), rows.getString("abbrev"),
                rows.getString("parody_name"), rows.getString("conference"), rows.getString("division")));
        } catch (SQLException e) { throw new StorageException("failed to load team display data", e); }
        return List.copyOf(teams);
    }

    @Override public Optional<TeamDisplayRecord> findDisplayData(long teamId) {
        String sql = "SELECT id, abbrev, parody_name, conference, division FROM teams WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, teamId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return Optional.empty();
                return Optional.of(new TeamDisplayRecord(row.getLong("id"), row.getString("abbrev"),
                    row.getString("parody_name"), row.getString("conference"), row.getString("division")));
            }
        } catch (SQLException e) { throw new StorageException("failed to load team display data", e); }
    }
}
