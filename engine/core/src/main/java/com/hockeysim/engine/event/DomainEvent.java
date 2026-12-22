package com.hockeysim.engine.event;

import com.hockeysim.engine.calendar.Phase;
import java.time.LocalDate;

public sealed interface DomainEvent permits DomainEvent.DayAdvanced, DomainEvent.PhaseChanged, DomainEvent.GameFinal {
    record DayAdvanced(LocalDate date) implements DomainEvent {}

    record PhaseChanged(Phase from, Phase to) implements DomainEvent {}

    record GameFinal(long gameId, int homeGoals, int awayGoals) implements DomainEvent {}
}
