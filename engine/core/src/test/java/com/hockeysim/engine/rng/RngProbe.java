package com.hockeysim.engine.rng;

public final class RngProbe {
    private RngProbe() {}

    public static void main(String[] args) {
        GameRandom game = new RngStreams(912345L).game(2026, 123456789L);
        var attempts = game.stream(Subsystem.GAME_ATTEMPTS);
        var goalie = game.stream(Subsystem.GAME_GOALIE_FORM, 987654L);
        System.out.println(attempts.nextLong() + "," + attempts.nextLong() + "," + goalie.nextLong());
    }
}
