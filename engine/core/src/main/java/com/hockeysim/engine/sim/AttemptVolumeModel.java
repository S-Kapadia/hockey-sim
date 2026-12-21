package com.hockeysim.engine.sim;

public interface AttemptVolumeModel {
    double expectedAttempts(AttemptRateContext context);
}
