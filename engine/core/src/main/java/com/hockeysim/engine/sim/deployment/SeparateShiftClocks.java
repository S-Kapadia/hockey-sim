package com.hockeysim.engine.sim.deployment;

public record SeparateShiftClocks(ShiftClock forwards, ShiftClock defensemen) {
    public int nextBoundarySeconds(int maxSegmentSeconds) {
        return Math.min(maxSegmentSeconds, Math.min(forwards.secondsRemaining(), defensemen.secondsRemaining()));
    }
}
