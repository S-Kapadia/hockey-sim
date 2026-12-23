package com.hockeysim.engine.ops;

import com.hockeysim.engine.calendar.DayAdvanceHandler;
import com.hockeysim.engine.calendar.LeagueCalendar;
import com.hockeysim.engine.event.DomainEvent;
import java.util.Objects;
import java.util.function.Consumer;

/** Simulates the schedule batch, if any, for each advanced league date. */
public final class RegularSeasonDayAdvanceHandler implements DayAdvanceHandler {
    private final RegularSeasonRunner runner;

    public RegularSeasonDayAdvanceHandler(RegularSeasonRunner runner) {
        this.runner = Objects.requireNonNull(runner);
    }

    @Override
    public void onDay(LeagueCalendar.DayState state, Consumer<DomainEvent> eventPublisher) {
        runner.runDate(state.seasonYear(), state.date(), eventPublisher);
    }
}
