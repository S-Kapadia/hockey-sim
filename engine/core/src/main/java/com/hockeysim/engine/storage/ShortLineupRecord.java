package com.hockeysim.engine.storage;

import java.time.LocalDate;

public record ShortLineupRecord(long gameId, LocalDate date, long teamId, int skaters, int goalies) {}
