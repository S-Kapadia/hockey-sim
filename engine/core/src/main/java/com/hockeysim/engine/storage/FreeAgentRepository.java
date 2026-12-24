package com.hockeysim.engine.storage;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface FreeAgentRepository {
    void add(long playerId);
    List<FreeAgentRecord> findEligible();
    void signEmergency(int season, long teamId, long playerId, LocalDate date);
    Map<Long, Integer> countEmergencySigningsByTeam(int season);
}
