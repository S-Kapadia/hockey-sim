package com.hockeysim.engine.sim.deployment;

public final class ShiftClock {
    private int secondsRemaining;

    public ShiftClock(int secondsRemaining) {
        if (secondsRemaining <= 0) throw new IllegalArgumentException("shift duration must be positive");
        this.secondsRemaining = secondsRemaining;
    }

    public boolean advance(int elapsedSeconds) {
        if (elapsedSeconds < 0) throw new IllegalArgumentException("elapsed seconds cannot be negative");
        secondsRemaining = Math.max(0, secondsRemaining - elapsedSeconds);
        return secondsRemaining == 0;
    }

    public int secondsRemaining() {
        return secondsRemaining;
    }
}
