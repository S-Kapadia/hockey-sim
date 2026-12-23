package com.hockeysim.engine.sim;

/** Aggregate completed player shifts for one game situation. */
public record ShiftLengthSummary(int shifts, long seconds) {
    public ShiftLengthSummary {
        if (shifts < 0 || seconds < 0) throw new IllegalArgumentException("shift totals cannot be negative");
    }
    public double meanSeconds() { return shifts == 0 ? 0 : (double) seconds / shifts; }
}
