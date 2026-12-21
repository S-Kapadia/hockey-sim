package com.hockeysim.engine.sim;

public record ThreeStar(int star, long playerId, boolean goalie, double score) {
    public ThreeStar {
        if (star < 1 || star > 3 || playerId <= 0 || !Double.isFinite(score)) {
            throw new IllegalArgumentException("invalid three-star entry");
        }
    }
}
