package com.hockeysim.engine.storage;

import java.util.List;

public interface ProspectPoolRepository {
    void add(long teamId, long playerId);
    List<Long> findByTeam(long teamId);
}
