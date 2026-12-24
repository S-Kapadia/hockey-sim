package com.hockeysim.engine.storage;

import java.time.LocalDate;

public record InjuredReserveRecord(long playerId, long teamId, LocalDate eligibleReturnDate) {}
