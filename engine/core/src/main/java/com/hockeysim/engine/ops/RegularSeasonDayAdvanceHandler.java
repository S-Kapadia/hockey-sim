package com.hockeysim.engine.ops;

import com.hockeysim.engine.calendar.DayAdvanceHandler;
import com.hockeysim.engine.calendar.LeagueCalendar;
import com.hockeysim.engine.event.DomainEvent;
import java.util.Objects;
import java.util.function.Consumer;
import java.time.LocalDate;
import java.util.function.Consumer;

/** Simulates the schedule batch, if any, for each advanced league date. */
public final class RegularSeasonDayAdvanceHandler implements DayAdvanceHandler {
    private final RegularSeasonRunner runner;
    private final Consumer<LocalDate> beforeDay;

    public RegularSeasonDayAdvanceHandler(RegularSeasonRunner runner) {
        this(runner, date -> {});
    }

    public RegularSeasonDayAdvanceHandler(RegularSeasonRunner runner, Consumer<LocalDate> beforeDay) {
        this.runner = Objects.requireNonNull(runner);
        this.beforeDay = Objects.requireNonNull(beforeDay);
    }

    @Override
    public void onDay(LeagueCalendar.DayState state, Consumer<DomainEvent> eventPublisher) {
        beforeDay.accept(state.date());
        runner.runDate(state.seasonYear(), state.date(), eventPublisher);
    }
}
