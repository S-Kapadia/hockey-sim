package com.hockeysim.engine.storage;

import java.util.Optional;

public interface LeagueRepository {
    void save(LeagueRecord league);

    Optional<LeagueRecord> find();
}
