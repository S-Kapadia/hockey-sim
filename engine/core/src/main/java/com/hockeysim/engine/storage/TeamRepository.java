package com.hockeysim.engine.storage;

import java.util.List;
import java.util.Optional;

public interface TeamRepository {
    void saveAll(List<TeamRecord> teams);
    long findIdByAbbrev(String abbrev);
    List<TeamRecord> findAll();
    List<TeamScheduleRecord> findAllScheduleData();
    List<Long> findAllIds();
    List<TeamDisplayRecord> findAllDisplayData();
    Optional<TeamDisplayRecord> findDisplayData(long teamId);
}
