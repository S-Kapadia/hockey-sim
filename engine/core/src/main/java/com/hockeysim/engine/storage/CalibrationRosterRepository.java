package com.hockeysim.engine.storage;

import java.util.List;

public interface CalibrationRosterRepository {
    List<CalibrationRosterPlayer> findByTeam(long teamId);
    List<CalibrationRosterPlayer> findAll();
    List<CalibrationRosterPlayer> findAllPlayerRatings();
}
