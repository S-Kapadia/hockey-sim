package com.hockeysim.engine.storage;

import com.hockeysim.engine.model.RosterStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class SqliteInjuredReserveRepository implements InjuredReserveRepository {
    private final Connection connection;
    public SqliteInjuredReserveRepository(Connection connection) { this.connection = connection; }

    @Override public void place(long playerId, long teamId, LocalDate eligibleReturnDate) {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO injured_reserve (player_id, team_id, eligible_return_date) VALUES (?, ?, ?)
                ON CONFLICT(player_id) DO UPDATE SET team_id=excluded.team_id, eligible_return_date=excluded.eligible_return_date
                """)) {
            statement.setLong(1, playerId); statement.setLong(2, teamId);
            statement.setString(3, eligibleReturnDate.toString()); statement.executeUpdate();
            new SqliteRosterSlotRepository(connection).assign(teamId, playerId, RosterStatus.RESERVE, null);
        } catch (SQLException e) { throw new StorageException("failed to place player on injured reserve", e); }
    }

    @Override public void remove(long playerId) {
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM injured_reserve WHERE player_id=?")) {
            statement.setLong(1, playerId); statement.executeUpdate();
        } catch (SQLException e) { throw new StorageException("failed to remove player from injured reserve", e); }
    }

    @Override public List<InjuredReserveRecord> findAll() {
        List<InjuredReserveRecord> records = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM injured_reserve ORDER BY team_id, player_id");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) records.add(new InjuredReserveRecord(rows.getLong("player_id"), rows.getLong("team_id"),
                LocalDate.parse(rows.getString("eligible_return_date"))));
        } catch (SQLException e) { throw new StorageException("failed to load injured reserve", e); }
        return List.copyOf(records);
    }
}
