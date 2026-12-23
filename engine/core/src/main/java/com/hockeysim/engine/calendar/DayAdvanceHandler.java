package com.hockeysim.engine.calendar;

import com.hockeysim.engine.event.DomainEvent;
import java.util.function.Consumer;

/** Runs persisted league operations for one fully advanced calendar date. */
@FunctionalInterface
public interface DayAdvanceHandler {
    void onDay(LeagueCalendar.DayState state, Consumer<DomainEvent> eventPublisher);

    static DayAdvanceHandler none() { return (state, events) -> {}; }
}
