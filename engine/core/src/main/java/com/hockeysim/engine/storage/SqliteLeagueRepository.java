package com.hockeysim.engine.storage;

import com.hockeysim.engine.params.ParamsVersion;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

public final class SqliteLeagueRepository implements LeagueRepository {
    private final Connection connection;

    public SqliteLeagueRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void save(LeagueRecord league) {
        String sql = """
            INSERT INTO league (id, name, seed, start_season, start_date, params_version, params_hash, created_at)
            VALUES (1, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                name = excluded.name,
                seed = excluded.seed,
                start_season = excluded.start_season,
                start_date = excluded.start_date,
                params_version = excluded.params_version,
                params_hash = excluded.params_hash,
                created_at = excluded.created_at
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, league.name());
            statement.setLong(2, league.seed());
            statement.setInt(3, league.startSeason());
            statement.setString(4, league.startDate().toString());
            statement.setString(5, league.paramsVersion().version());
            statement.setString(6, league.paramsVersion().sha256Hash());
            statement.setString(7, league.createdAt().toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new StorageException("failed to save league record", e);
        }
    }

    @Override
    public Optional<LeagueRecord> find() {
        String sql = "SELECT name, seed, start_season, start_date, params_version, params_hash, created_at "
            + "FROM league WHERE id = 1";
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                return Optional.empty();
            }
            return Optional.of(new LeagueRecord(
                resultSet.getString("name"),
                resultSet.getLong("seed"),
                resultSet.getInt("start_season"),
                LocalDate.parse(resultSet.getString("start_date")),
                new ParamsVersion(resultSet.getString("params_version"), resultSet.getString("params_hash")),
                Instant.parse(resultSet.getString("created_at"))));
        } catch (SQLException e) {
            throw new StorageException("failed to load league record", e);
        }
    }
}
