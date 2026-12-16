package com.hockeysim.engine.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.event.DomainEvent;
import com.hockeysim.engine.event.InMemoryEventBus;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class LeagueCalendarTest {

    @Test
    void advancingByDaysMovesTheDateForward() {
        LeagueCalendar calendar = LeagueCalendar.start(LocalDate.of(2026, 10, 1), 2026, new InMemoryEventBus());

        calendar.advance(new AdvanceTarget.Days(5));

        assertEquals(LocalDate.of(2026, 10, 6), calendar.currentDate());
    }

    @Test
    void advancingUntilADateStopsExactlyOnThatDate() {
        LeagueCalendar calendar = LeagueCalendar.start(LocalDate.of(2026, 10, 1), 2026, new InMemoryEventBus());

        calendar.advance(new AdvanceTarget.UntilDate(LocalDate.of(2026, 10, 10)));

        assertEquals(LocalDate.of(2026, 10, 10), calendar.currentDate());
    }

    @Test
    void advancingUntilADateInThePastIsANoOp() {
        LeagueCalendar calendar = LeagueCalendar.start(LocalDate.of(2026, 10, 1), 2026, new InMemoryEventBus());

        calendar.advance(new AdvanceTarget.UntilDate(LocalDate.of(2026, 9, 1)));

        assertEquals(LocalDate.of(2026, 10, 1), calendar.currentDate());
    }

    @Test
    void advancingUntilAPhaseWalksThroughEveryDayOfTheCurrentPhase() {
        LeagueCalendar calendar = LeagueCalendar.start(LocalDate.of(2026, 10, 1), 2026, new InMemoryEventBus());
        assertEquals(Phase.PRESEASON, calendar.currentPhase());

        calendar.advance(new AdvanceTarget.UntilPhase(Phase.REGULAR_SEASON));

        assertEquals(Phase.REGULAR_SEASON, calendar.currentPhase());
        assertEquals(LocalDate.of(2026, 10, 1).plusDays(Phase.PRESEASON.durationDays()), calendar.currentDate());
    }

    @Test
    void aFullCycleOfPhasesReturnsToPreseasonOnTheSameMonthAndDayWithSeasonYearIncremented() {
        LeagueCalendar calendar = LeagueCalendar.start(LocalDate.of(2026, 10, 1), 2026, new InMemoryEventBus());

        for (int i = 0; i < Phase.values().length; i++) {
            Phase before = calendar.currentPhase();
            calendar.advance(new AdvanceTarget.UntilPhase(before.next()));
        }

        assertEquals(Phase.PRESEASON, calendar.currentPhase());
        assertEquals(LocalDate.of(2027, 10, 1), calendar.currentDate());
        assertEquals(2027, calendar.seasonYear());
    }

    @Test
    void aSecondFullCycleAlsoLandsExactlyOnTheAnchorDateWithNoDrift() {
        LeagueCalendar calendar = LeagueCalendar.start(LocalDate.of(2026, 10, 1), 2026, new InMemoryEventBus());

        for (int cycle = 0; cycle < 2; cycle++) {
            for (int i = 0; i < Phase.values().length; i++) {
                Phase before = calendar.currentPhase();
                calendar.advance(new AdvanceTarget.UntilPhase(before.next()));
            }
        }

        assertEquals(LocalDate.of(2028, 10, 1), calendar.currentDate());
        assertEquals(2028, calendar.seasonYear());
    }

    @Test
    void advancingNSeasonsIncrementsSeasonYearByNAndLandsOnTheAnchorDate() {
        LeagueCalendar calendar = LeagueCalendar.start(LocalDate.of(2026, 10, 1), 2026, new InMemoryEventBus());

        calendar.advance(new AdvanceTarget.Seasons(2));

        assertEquals(LocalDate.of(2028, 10, 1), calendar.currentDate());
        assertEquals(2028, calendar.seasonYear());
        assertEquals(Phase.PRESEASON, calendar.currentPhase());
    }

    @Test
    void untilEventIsNotWiredUpYet() {
        LeagueCalendar calendar = LeagueCalendar.start(LocalDate.of(2026, 10, 1), 2026, new InMemoryEventBus());

        assertThrows(UnsupportedOperationException.class,
            () -> calendar.advance(new AdvanceTarget.UntilEvent("trade_deadline")));
    }

    @Test
    void everyDayPublishesADayAdvancedEventAndPhaseCrossingsPublishPhaseChanged() {
        InMemoryEventBus eventBus = new InMemoryEventBus();
        List<DomainEvent> seen = new ArrayList<>();
        eventBus.subscribe(seen::add);
        LeagueCalendar calendar = LeagueCalendar.start(LocalDate.of(2026, 10, 1), 2026, eventBus);

        calendar.advance(new AdvanceTarget.UntilPhase(Phase.REGULAR_SEASON));

        long dayAdvancedCount = seen.stream().filter(e -> e instanceof DomainEvent.DayAdvanced).count();
        long phaseChangedCount = seen.stream().filter(e -> e instanceof DomainEvent.PhaseChanged).count();
        assertEquals(Phase.PRESEASON.durationDays(), dayAdvancedCount);
        assertEquals(1, phaseChangedCount);
        assertTrue(seen.get(seen.size() - 1) instanceof DomainEvent.PhaseChanged);
    }

    @Test
    void resumePicksUpExactlyWhereItLeftOff() {
        LeagueCalendar original = LeagueCalendar.start(LocalDate.of(2026, 10, 1), 2026, new InMemoryEventBus());
        original.advance(new AdvanceTarget.Days(5));

        LeagueCalendar resumed = LeagueCalendar.resume(
            original.currentDate(), original.currentPhase(), original.seasonYear(),
            original.daysRemainingInPhase(), original.seasonAnchor(), new InMemoryEventBus());
        resumed.advance(new AdvanceTarget.Days(5));

        assertEquals(LocalDate.of(2026, 10, 11), resumed.currentDate());
    }
}
