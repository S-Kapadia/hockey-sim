package com.hockeysim.engine.rng;

import java.util.random.RandomGenerator;

/** Pure per-game stream factory; each request starts an independent keyed stream. */
public final class GameRandom {
    private final RngStreams root;
    private final int season;
    private final long gameId;

    GameRandom(RngStreams root, int season, long gameId) {
        this.root = root;
        this.season = season;
        this.gameId = gameId;
    }

    public long gameId() {
        return gameId;
    }

    public int season() {
        return season;
    }

    public RandomGenerator stream(Subsystem subsystem) {
        return root.gameStream(season, gameId, subsystem, null);
    }

    public RandomGenerator stream(Subsystem subsystem, long playerId) {
        if (playerId <= 0) {
            throw new IllegalArgumentException("playerId must be positive");
        }
        return stream(subsystem, "player:" + playerId);
    }

    public RandomGenerator stream(Subsystem subsystem, String discriminator) {
        if (discriminator == null || discriminator.isBlank()) {
            throw new IllegalArgumentException("discriminator must not be blank");
        }
        return root.gameStream(season, gameId, subsystem, discriminator);
    }
}
