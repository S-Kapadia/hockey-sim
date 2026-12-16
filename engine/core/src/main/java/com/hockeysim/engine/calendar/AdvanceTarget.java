package com.hockeysim.engine.calendar;

import java.time.LocalDate;

public sealed interface AdvanceTarget {
    record Days(int count) implements AdvanceTarget {
        public Days {
            if (count <= 0) {
                throw new IllegalArgumentException("count must be positive, got " + count);
            }
        }
    }

    record UntilDate(LocalDate date) implements AdvanceTarget {}

    record UntilPhase(Phase phase) implements AdvanceTarget {}

    record Seasons(int count) implements AdvanceTarget {
        public Seasons {
            if (count <= 0) {
                throw new IllegalArgumentException("count must be positive, got " + count);
            }
        }
    }

    record UntilEvent(String name) implements AdvanceTarget {}
}
