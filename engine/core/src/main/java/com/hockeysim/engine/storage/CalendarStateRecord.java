package com.hockeysim.engine.storage;

import com.hockeysim.engine.calendar.Phase;
import java.time.LocalDate;

public record CalendarStateRecord(LocalDate currentDate, Phase phase, int seasonYear, int daysRemainingInPhase) {}
