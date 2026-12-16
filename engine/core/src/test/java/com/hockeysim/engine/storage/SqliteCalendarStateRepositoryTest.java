package com.hockeysim.engine.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.calendar.Phase;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteCalendarStateRepositoryTest {

    @Test
    void savingAndFindingRoundTrips(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("calendar.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            CalendarStateRepository repository = new SqliteCalendarStateRepository(connection);

            CalendarStateRecord record =
                new CalendarStateRecord(LocalDate.of(2026, 10, 1), Phase.PRESEASON, 2026, 14);
            repository.save(record);

            Optional<CalendarStateRecord> loaded = repository.find();
            assertTrue(loaded.isPresent());
            assertEquals(record, loaded.get());
        }
    }

    @Test
    void savingTwiceOverwritesTheSingletonRow(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("calendar-overwrite.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            CalendarStateRepository repository = new SqliteCalendarStateRepository(connection);

            repository.save(new CalendarStateRecord(LocalDate.of(2026, 10, 1), Phase.PRESEASON, 2026, 14));
            repository.save(new CalendarStateRecord(LocalDate.of(2026, 10, 15), Phase.REGULAR_SEASON, 2026, 182));

            Optional<CalendarStateRecord> loaded = repository.find();
            assertEquals(
                new CalendarStateRecord(LocalDate.of(2026, 10, 15), Phase.REGULAR_SEASON, 2026, 182), loaded.get());
        }
    }
}
