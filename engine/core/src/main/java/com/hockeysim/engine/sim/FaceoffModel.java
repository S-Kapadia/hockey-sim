package com.hockeysim.engine.sim;

import java.util.random.RandomGenerator;

public interface FaceoffModel {
    FaceoffOutcome sample(FaceoffContext context, RandomGenerator random);
}
