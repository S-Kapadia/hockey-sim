package com.hockeysim.engine.storage;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

public interface FreeAgentRepository {
    void add(long playerId);
    List<FreeAgentRecord> findEligible();
    void signEmergency(int season, long teamId, long playerId, LocalDate date);
    void releaseEmergency(int season, long teamId, long playerId, LocalDate date);
    boolean isEmergencySigning(int season, long teamId, long playerId);
    Set<Long> findActiveEmergencySignings(int season);
    Map<Long, Integer> countEmergencySigningsByTeam(int season);
    Map<Long, Integer> peakRosterSizesByTeam(int season);
}
