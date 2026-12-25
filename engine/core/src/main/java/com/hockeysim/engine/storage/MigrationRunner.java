package com.hockeysim.engine.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class MigrationRunner {

    public boolean isCurrent(Connection connection, List<Migration> migrations) throws SQLException {
        int expected = migrations.stream().mapToInt(Migration::version).max().orElse(0);
        return schemaVersion(connection) == expected;
    }

    public int schemaVersion(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery("SELECT MAX(version) FROM schema_migrations")) {
            if (!resultSet.next()) return 0;
            int version = resultSet.getInt(1);
            return resultSet.wasNull() ? 0 : version;
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("no such table: schema_migrations")) return 0;
            throw e;
        }
    }

    public void migrate(Connection connection, List<Migration> migrations) throws SQLException {
        int expected = migrations.stream().mapToInt(Migration::version).max().orElse(0);
        int current = schemaVersion(connection);
        if (current > expected) {
            throw new SQLException("save schema version " + current + " is newer than supported version " + expected);
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS schema_migrations (version INTEGER PRIMARY KEY)");
        }

        Set<Integer> applied = appliedVersions(connection);
        List<Migration> pending = migrations.stream()
            .sorted(Comparator.comparingInt(Migration::version))
            .filter(migration -> !applied.contains(migration.version()))
            .toList();

        for (Migration migration : pending) {
            connection.setAutoCommit(false);
            try {
                try (Statement statement = connection.createStatement()) {
                    for (String sql : migration.statements()) {
                        statement.execute(sql);
                    }
                }
                try (PreparedStatement insert =
                        connection.prepareStatement("INSERT INTO schema_migrations (version) VALUES (?)")) {
                    insert.setInt(1, migration.version());
                    insert.executeUpdate();
                }
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    private Set<Integer> appliedVersions(Connection connection) throws SQLException {
        Set<Integer> versions = new HashSet<>();
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery("SELECT version FROM schema_migrations")) {
            while (resultSet.next()) {
                versions.add(resultSet.getInt("version"));
            }
        }
        return versions;
    }
}
