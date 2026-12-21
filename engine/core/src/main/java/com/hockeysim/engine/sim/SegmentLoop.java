package com.hockeysim.engine.sim;

import com.hockeysim.engine.seam.TeamController;

public interface SegmentLoop {
    GameResult simulate(GameInput input, TeamController home, TeamController away);
}
