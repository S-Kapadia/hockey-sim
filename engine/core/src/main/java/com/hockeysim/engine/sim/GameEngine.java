package com.hockeysim.engine.sim;

import com.hockeysim.engine.seam.TeamController;

public interface GameEngine {
    GameResult simulate(GameInput input, TeamController home, TeamController away);
}
