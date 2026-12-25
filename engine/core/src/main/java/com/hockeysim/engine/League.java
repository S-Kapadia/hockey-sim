package com.hockeysim.engine;

import com.hockeysim.engine.calendar.AdvanceTarget;
import com.hockeysim.engine.calendar.DayAdvanceHandler;
import com.hockeysim.engine.calendar.LeagueCalendar;
import com.hockeysim.engine.event.DomainEvent;
import com.hockeysim.engine.event.EventBus;
import com.hockeysim.engine.event.InMemoryEventBus;
import com.hockeysim.engine.model.LeagueConfig;
import com.hockeysim.engine.params.ParamsVersion;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.storage.CalendarStateRecord;
import com.hockeysim.engine.storage.CalendarStateRepository;
import com.hockeysim.engine.storage.LeagueRecord;
import com.hockeysim.engine.storage.LeagueRepository;
import com.hockeysim.engine.storage.Migrations;
import com.hockeysim.engine.storage.MigrationRunner;
import com.hockeysim.engine.storage.SqliteCalendarStateRepository;
import com.hockeysim.engine.storage.SqliteLeagueRepository;
import com.hockeysim.engine.storage.StorageException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.MonthDay;
import java.util.function.Consumer;

public final class League {
    private final LeagueCalendar calendar;
    private final EventBus eventBus;
    private final CalendarStateRepository calendarStateRepository;
    private final RngStreams rngStreams;
    private final DayAdvanceHandler dayAdvanceHandler;

    private League(
            LeagueCalendar calendar,
            EventBus eventBus,
            CalendarStateRepository calendarStateRepository,
            RngStreams rngStreams,
            DayAdvanceHandler dayAdvanceHandler) {
        this.calendar = calendar;
        this.eventBus = eventBus;
        this.calendarStateRepository = calendarStateRepository;
        this.rngStreams = rngStreams;
        this.dayAdvanceHandler = dayAdvanceHandler;
    }

    public static League create(LeagueConfig config, ParamsVersion paramsVersion, Connection connection, Clock clock) {
        return create(config, paramsVersion, connection, clock, DayAdvanceHandler.none());
    }

    public static League create(LeagueConfig config, ParamsVersion paramsVersion, Connection connection, Clock clock,
            DayAdvanceHandler dayAdvanceHandler) {
        migrate(connection);

        EventBus eventBus = new InMemoryEventBus();
        LeagueRepository leagueRepository = new SqliteLeagueRepository(connection);
        CalendarStateRepository calendarStateRepository = new SqliteCalendarStateRepository(connection);
        LeagueCalendar calendar = LeagueCalendar.start(config.startDate(), config.startSeason(), eventBus);
        RngStreams rngStreams = new RngStreams(config.seed());

        leagueRepository.save(new LeagueRecord(
            config.name(), config.seed(), config.startSeason(), config.startDate(), paramsVersion, clock.instant()));
        persistCalendarState(calendarStateRepository, calendar);

        return new League(calendar, eventBus, calendarStateRepository, rngStreams, dayAdvanceHandler);
    }

    public static League open(Connection connection) {
        return open(connection, DayAdvanceHandler.none());
    }

    public static League open(Connection connection, DayAdvanceHandler dayAdvanceHandler) {
        migrateIfNeeded(connection);

        LeagueRepository leagueRepository = new SqliteLeagueRepository(connection);
        CalendarStateRepository calendarStateRepository = new SqliteCalendarStateRepository(connection);

        LeagueRecord leagueRecord = leagueRepository.find()
            .orElseThrow(() -> new IllegalStateException("no league found in this save"));
        CalendarStateRecord calendarStateRecord = calendarStateRepository.find()
            .orElseThrow(() -> new IllegalStateException("no calendar state found in this save"));

        EventBus eventBus = new InMemoryEventBus();
        LeagueCalendar calendar = LeagueCalendar.resume(
            calendarStateRecord.currentDate(),
            calendarStateRecord.phase(),
            calendarStateRecord.seasonYear(),
            calendarStateRecord.daysRemainingInPhase(),
            MonthDay.from(leagueRecord.startDate()),
            eventBus);
        RngStreams rngStreams = new RngStreams(leagueRecord.seed());

        return new League(calendar, eventBus, calendarStateRepository, rngStreams, dayAdvanceHandler);
    }

    public static League open(Connection connection, ParamsVersion expectedParams, DayAdvanceHandler dayAdvanceHandler) {
        try {
            MigrationRunner migrations = new MigrationRunner();
            if (!migrations.isCurrent(connection, Migrations.ALL)) migrate(connection);
            LeagueRecord existing = new SqliteLeagueRepository(connection).find()
                .orElseThrow(() -> new IllegalStateException("no league found in this save"));
            if (!existing.paramsVersion().equals(expectedParams)) migrate(connection);
        } catch (SQLException e) {
            throw new StorageException("failed to inspect schema before opening league", e);
        }
        return openWithoutMigration(connection, dayAdvanceHandler);
    }

    private static League openWithoutMigration(Connection connection, DayAdvanceHandler dayAdvanceHandler) {
        LeagueRepository leagueRepository = new SqliteLeagueRepository(connection);
        CalendarStateRepository calendarStateRepository = new SqliteCalendarStateRepository(connection);
        LeagueRecord leagueRecord = leagueRepository.find()
            .orElseThrow(() -> new IllegalStateException("no league found in this save"));
        CalendarStateRecord calendarStateRecord = calendarStateRepository.find()
            .orElseThrow(() -> new IllegalStateException("no calendar state found in this save"));
        EventBus eventBus = new InMemoryEventBus();
        LeagueCalendar calendar = LeagueCalendar.resume(calendarStateRecord.currentDate(), calendarStateRecord.phase(),
            calendarStateRecord.seasonYear(), calendarStateRecord.daysRemainingInPhase(),
            MonthDay.from(leagueRecord.startDate()), eventBus);
        return new League(calendar, eventBus, calendarStateRepository, new RngStreams(leagueRecord.seed()), dayAdvanceHandler);
    }

    public void advance(AdvanceTarget target) {
        calendar.advance(target, state -> {
            dayAdvanceHandler.onDay(state, eventBus::publish);
            persistCalendarState(calendarStateRepository, calendar);
        });
    }

    public void subscribe(Consumer<DomainEvent> listener) {
        eventBus.subscribe(listener);
    }

    public RngStreams rngStreams() {
        return rngStreams;
    }

    public LeagueCalendar calendar() {
        return calendar;
    }

    private static void migrate(Connection connection) {
        try {
            new MigrationRunner().migrate(connection, Migrations.ALL);
        } catch (SQLException e) {
            // Matches every repository in com.hockeysim.engine.storage, which
            // wraps JDBC failures in this same unchecked type -- a caller
            // handling storage failures from League should only ever need to
            // catch one exception type, not StorageException here and a
            // different one for migration.
            throw new StorageException("failed to run migrations", e);
        }
    }

    private static void migrateIfNeeded(Connection connection) {
        try {
            MigrationRunner runner = new MigrationRunner();
            if (!runner.isCurrent(connection, Migrations.ALL)) migrate(connection);
        } catch (SQLException e) {
            throw new StorageException("failed to inspect schema before opening league", e);
        }
    }

    private static void persistCalendarState(CalendarStateRepository repository, LeagueCalendar calendar) {
        repository.save(new CalendarStateRecord(
            calendar.currentDate(), calendar.currentPhase(), calendar.seasonYear(), calendar.daysRemainingInPhase()));
    }
}
