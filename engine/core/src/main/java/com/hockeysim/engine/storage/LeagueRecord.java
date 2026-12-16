package com.hockeysim.engine.storage;

import com.hockeysim.engine.params.ParamsVersion;
import java.time.Instant;
import java.time.LocalDate;

public record LeagueRecord(
    String name, long seed, int startSeason, LocalDate startDate, ParamsVersion paramsVersion, Instant createdAt) {}
