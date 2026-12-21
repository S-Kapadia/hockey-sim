package com.hockeysim.engine.storage;

import java.util.List;

public interface TeamRepository {
    void saveAll(List<TeamRecord> teams);
    long findIdByAbbrev(String abbrev);
    List<TeamRecord> findAll();
    List<Long> findAllIds();
}
