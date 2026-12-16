package com.hockeysim.engine.model;

import java.time.LocalDate;

public record LeagueConfig(String name, long seed, int startSeason, LocalDate startDate) {}
