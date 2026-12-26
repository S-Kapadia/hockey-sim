package com.hockeysim.engine.storage;

import com.hockeysim.engine.model.RosterStatus;
import java.util.List;

public interface RosterSlotRepository {
    void assign(long teamId, long playerId, RosterStatus status, Double capHitProxy);
    List<RosterSlotRecord> findByTeam(long teamId);
    List<RosterSlotRecord> findAll();
    List<JerseyConflict> findActiveJerseyConflicts();
}
