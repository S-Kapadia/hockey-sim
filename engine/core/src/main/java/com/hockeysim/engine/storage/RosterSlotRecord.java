package com.hockeysim.engine.storage;

import com.hockeysim.engine.model.RosterStatus;

public record RosterSlotRecord(long teamId, long playerId, RosterStatus status, Double capHitProxy) {}
