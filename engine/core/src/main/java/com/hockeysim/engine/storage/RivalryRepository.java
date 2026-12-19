package com.hockeysim.engine.storage;

import java.util.List;

public interface RivalryRepository {
    void saveAll(List<RivalryRecord> rivalries);
    List<RivalryRecord> findAll();
}
