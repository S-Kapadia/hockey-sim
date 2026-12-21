package com.hockeysim.engine.sim;

import com.hockeysim.engine.sim.penalties.PenaltyContext;
import com.hockeysim.engine.sim.penalties.PenaltyOutcome;
import java.util.random.RandomGenerator;

public interface PenaltyModel {
    PenaltyOutcome sample(PenaltyContext context, RandomGenerator random);
}
