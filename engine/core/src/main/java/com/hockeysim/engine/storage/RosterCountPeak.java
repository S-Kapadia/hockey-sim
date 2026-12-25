package com.hockeysim.engine.storage;

import java.time.LocalDate;

public record RosterCountPeak(long teamId, int activeCount, LocalDate date, String operationPoint) {}
