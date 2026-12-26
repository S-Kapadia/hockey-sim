package com.hockeysim.engine.storage;

public record ScoringAuditTotals(long teamPowerPlayGoals, long eventPowerPlayGoals,
        long playerPowerPlayGoals, long eventPowerPlayAssists, long playerPowerPlayAssists,
        long eventShortHandedGoals, long playerShortHandedGoals,
        long eventShortHandedAssists, long playerShortHandedAssists,
        long evenStrengthGoals, long emptyNetGoals, long plusMinusSum) {}
