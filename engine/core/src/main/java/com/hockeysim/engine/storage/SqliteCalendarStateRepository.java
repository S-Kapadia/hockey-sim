package com.hockeysim.engine.storage;

import com.hockeysim.engine.calendar.Phase;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Optional;

public final class SqliteCalendarStateRepository implements CalendarStateRepository {
    private final Connection connection;

    public SqliteCalendarStateRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void save(CalendarStateRecord state) {
        String sql = """
            INSERT INTO calendar_state (id, sim_date, phase, season_year, days_remaining_in_phase)
            VALUES (1, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                sim_date = excluded.sim_date,
                phase = excluded.phase,
                season_year = excluded.season_year,
                days_remaining_in_phase = excluded.days_remaining_in_phase
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, state.currentDate().toString());
            statement.setString(2, state.phase().name());
            statement.setInt(3, state.seasonYear());
            statement.setInt(4, state.daysRemainingInPhase());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new StorageException("failed to save calendar state", e);
        }
    }

    @Override
    public Optional<CalendarStateRecord> find() {
        String sql = "SELECT sim_date, phase, season_year, days_remaining_in_phase FROM calendar_state WHERE id = 1";
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                return Optional.empty();
            }
            return Optional.of(new CalendarStateRecord(
                LocalDate.parse(resultSet.getString("sim_date")),
                Phase.valueOf(resultSet.getString("phase")),
                resultSet.getInt("season_year"),
                resultSet.getInt("days_remaining_in_phase")));
        } catch (SQLException e) {
            throw new StorageException("failed to load calendar state", e);
        }
    }
}
