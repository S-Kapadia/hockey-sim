package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.GamePlayParams;

public final class GoaliePullPolicy {
    private final GamePlayParams params;

    public GoaliePullPolicy(GamePlayParams params) {
        this.params = params;
    }

    public boolean shouldPull(int deficit, int secondsRemaining, boolean powerPlay) {
        return deficit > 0 && deficit <= 2 && secondsRemaining <= params.emptyNetPullSeconds() && !powerPlay;
    }
}
