package com.hockeysim.engine.storage;

import com.hockeysim.engine.model.RosterStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

public final class SqliteRosterSlotRepository implements RosterSlotRepository {
    private final Connection connection;

    public SqliteRosterSlotRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void assign(long teamId, long playerId, RosterStatus status, Double capHitProxy) {
        String sql = "INSERT INTO roster_slots (team_id, player_id, roster_status, cap_hit_proxy) VALUES (?, ?, ?, ?) "
            + "ON CONFLICT(team_id, player_id) DO UPDATE SET roster_status=excluded.roster_status, cap_hit_proxy=excluded.cap_hit_proxy";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, teamId);
            statement.setLong(2, playerId);
            statement.setString(3, status.name());
            if (capHitProxy == null) {
                statement.setNull(4, Types.REAL);
            } else {
                statement.setDouble(4, capHitProxy);
            }
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new StorageException("failed to assign roster slot", e);
        }
    }

    @Override
    public List<RosterSlotRecord> findByTeam(long teamId) {
        String sql = "SELECT team_id, player_id, roster_status, cap_hit_proxy FROM roster_slots WHERE team_id = ?";
        List<RosterSlotRecord> slots = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, teamId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    double capHitProxy = resultSet.getDouble("cap_hit_proxy");
                    Double capHitProxyBoxed = resultSet.wasNull() ? null : capHitProxy;
                    slots.add(new RosterSlotRecord(
                        resultSet.getLong("team_id"), resultSet.getLong("player_id"),
                        RosterStatus.valueOf(resultSet.getString("roster_status")),
                        capHitProxyBoxed));
                }
            }
        } catch (SQLException e) {
            throw new StorageException("failed to load roster slots for team", e);
        }
        return slots;
    }

    @Override
    public List<RosterSlotRecord> findAll() {
        String sql = "SELECT team_id, player_id, roster_status, cap_hit_proxy FROM roster_slots ORDER BY team_id, player_id";
        List<RosterSlotRecord> slots = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql); ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                double capHitProxy = resultSet.getDouble("cap_hit_proxy");
                Double capHitProxyBoxed = resultSet.wasNull() ? null : capHitProxy;
                slots.add(new RosterSlotRecord(resultSet.getLong("team_id"), resultSet.getLong("player_id"),
                    RosterStatus.valueOf(resultSet.getString("roster_status")), capHitProxyBoxed));
            }
        } catch (SQLException e) { throw new StorageException("failed to load all roster slots", e); }
        return List.copyOf(slots);
    }

    @Override public List<JerseyConflict> findActiveJerseyConflicts() {
        String sql = "SELECT r.team_id, p.preferred_jersey_number, COUNT(*) active_players "
            + "FROM roster_slots r JOIN players p ON p.id=r.player_id "
            + "WHERE r.roster_status='ACTIVE' GROUP BY r.team_id, p.preferred_jersey_number "
            + "HAVING COUNT(*)>1 ORDER BY r.team_id, p.preferred_jersey_number";
        List<JerseyConflict> conflicts = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql); ResultSet rows = statement.executeQuery()) {
            while (rows.next()) conflicts.add(new JerseyConflict(rows.getLong("team_id"),
                rows.getInt("preferred_jersey_number"), rows.getInt("active_players")));
        } catch (SQLException e) { throw new StorageException("failed to check active jersey numbers", e); }
        return List.copyOf(conflicts);
    }
}
