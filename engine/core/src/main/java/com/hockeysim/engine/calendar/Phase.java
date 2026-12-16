package com.hockeysim.engine.calendar;

public enum Phase {
    PRESEASON(14),
    REGULAR_SEASON(182),
    PLAYOFFS(35),
    STAFF_CHANGES(7),
    AWARDS(3),
    RETIREMENTS(3),
    DRAFT_LOTTERY(1),
    DRAFT(2),
    RESIGNING_BUYOUTS(10),
    FREE_AGENCY(14),
    DEVELOPMENT(5),
    ROLLOVER(1);

    private final int nominalDurationDays;

    Phase(int nominalDurationDays) {
        this.nominalDurationDays = nominalDurationDays;
    }

    // "Nominal" because ROLLOVER's actual length is computed dynamically by
    // LeagueCalendar (anchored to the next season's start date) and ignores
    // this value; every other phase uses it as-is.
    public int durationDays() {
        return nominalDurationDays;
    }

    // Cycles through the state machine in declaration order (doc 14) -- do
    // not reorder these constants without updating this contract.
    public Phase next() {
        Phase[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
