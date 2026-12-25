package com.hockeysim.api;

public final class LeagueNotFoundException extends RuntimeException {
    public LeagueNotFoundException(String id) {
        super("League not found: " + id);
    }
}
