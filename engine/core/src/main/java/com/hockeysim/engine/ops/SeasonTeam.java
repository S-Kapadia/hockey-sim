package com.hockeysim.engine.ops;

public record SeasonTeam(long id, String conference, String division) {
    public SeasonTeam {
        if (id <= 0 || conference == null || conference.isBlank() || division == null || division.isBlank()) {
            throw new IllegalArgumentException("invalid season team alignment");
        }
    }
}
