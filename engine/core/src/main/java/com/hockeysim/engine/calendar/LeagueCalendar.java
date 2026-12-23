package com.hockeysim.engine.calendar;

import com.hockeysim.engine.event.DomainEvent;
import com.hockeysim.engine.event.EventBus;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.temporal.ChronoUnit;
import java.util.function.Consumer;

public final class LeagueCalendar {
    private LocalDate currentDate;
    private Phase currentPhase;
    private int seasonYear;
    private int daysRemainingInPhase;
    private final MonthDay seasonAnchor;
    private final EventBus eventBus;

    private LeagueCalendar(
            LocalDate currentDate,
            Phase currentPhase,
            int seasonYear,
            int daysRemainingInPhase,
            MonthDay seasonAnchor,
            EventBus eventBus) {
        this.currentDate = currentDate;
        this.currentPhase = currentPhase;
        this.seasonYear = seasonYear;
        this.daysRemainingInPhase = daysRemainingInPhase;
        this.seasonAnchor = seasonAnchor;
        this.eventBus = eventBus;
    }

    public static LeagueCalendar start(LocalDate startDate, int startSeasonYear, EventBus eventBus) {
        return new LeagueCalendar(
            startDate, Phase.PRESEASON, startSeasonYear, Phase.PRESEASON.durationDays(),
            MonthDay.from(startDate), eventBus);
    }

    public static LeagueCalendar resume(
            LocalDate currentDate,
            Phase currentPhase,
            int seasonYear,
            int daysRemainingInPhase,
            MonthDay seasonAnchor,
            EventBus eventBus) {
        return new LeagueCalendar(currentDate, currentPhase, seasonYear, daysRemainingInPhase, seasonAnchor, eventBus);
    }

    public LocalDate currentDate() {
        return currentDate;
    }

    public Phase currentPhase() {
        return currentPhase;
    }

    public int seasonYear() {
        return seasonYear;
    }

    public int daysRemainingInPhase() {
        return daysRemainingInPhase;
    }

    public MonthDay seasonAnchor() {
        return seasonAnchor;
    }

    public void advance(AdvanceTarget target) {
        advance(target, ignored -> {});
    }

    public void advance(AdvanceTarget target, Consumer<DayState> afterDay) {
        switch (target) {
            case AdvanceTarget.Days days -> {
                for (int i = 0; i < days.count(); i++) {
                    advanceOneDay(afterDay);
                }
            }
            case AdvanceTarget.UntilDate untilDate -> {
                while (currentDate.isBefore(untilDate.date())) {
                    advanceOneDay(afterDay);
                }
            }
            case AdvanceTarget.UntilPhase untilPhase -> {
                while (currentPhase != untilPhase.phase()) {
                    advanceOneDay(afterDay);
                }
            }
            case AdvanceTarget.Seasons seasons -> {
                for (int i = 0; i < seasons.count(); i++) {
                    int targetSeasonYear = seasonYear + 1;
                    while (seasonYear < targetSeasonYear) {
                        advanceOneDay(afterDay);
                    }
                }
            }
            case AdvanceTarget.UntilEvent untilEvent -> throw new UnsupportedOperationException(
                "UntilEvent(\"" + untilEvent.name() + "\") is not wired up yet -- "
                    + "deadline/event dates are an E3 decision (doc 13)");
        }
    }

    private void advanceOneDay(Consumer<DayState> afterDay) {
        LocalDate previousDate = currentDate;
        Phase previousPhase = currentPhase;
        int previousSeason = seasonYear;
        int previousDaysRemaining = daysRemainingInPhase;
        currentDate = currentDate.plusDays(1);
        daysRemainingInPhase--;
        Phase phaseChangedFrom = null;
        if (daysRemainingInPhase <= 0) {
            phaseChangedFrom = currentPhase;
            currentPhase = currentPhase.next();
            if (currentPhase == Phase.PRESEASON) {
                seasonYear++;
            }
            daysRemainingInPhase = lengthOf(currentPhase);
        }
        try {
            afterDay.accept(new DayState(currentDate, currentPhase, seasonYear, daysRemainingInPhase));
        } catch (RuntimeException e) {
            currentDate = previousDate;
            currentPhase = previousPhase;
            seasonYear = previousSeason;
            daysRemainingInPhase = previousDaysRemaining;
            throw e;
        }
        eventBus.publish(new DomainEvent.DayAdvanced(currentDate));
        if (phaseChangedFrom != null) {
            eventBus.publish(new DomainEvent.PhaseChanged(phaseChangedFrom, currentPhase));
        }
    }

    public record DayState(LocalDate date, Phase phase, int seasonYear, int daysRemainingInPhase) {}

    private int lengthOf(Phase phase) {
        if (phase != Phase.ROLLOVER) {
            return phase.durationDays();
        }
        // Anchor ROLLOVER to end exactly on next season's start date, so
        // fixed-length drift in the other 11 phases never accumulates across
        // seasons -- every PRESEASON begins on the same month/day forever.
        LocalDate nextAnchorDate = seasonAnchor.atYear(seasonYear + 1);
        long days = ChronoUnit.DAYS.between(currentDate, nextAnchorDate);
        return (int) Math.max(1, days);
    }
}
