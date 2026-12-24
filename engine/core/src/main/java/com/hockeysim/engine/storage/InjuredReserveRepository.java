package com.hockeysim.engine.storage;

import java.time.LocalDate;
import java.util.List;

public interface InjuredReserveRepository {
    void place(long playerId, long teamId, LocalDate eligibleReturnDate);
    void remove(long playerId);
    List<InjuredReserveRecord> findAll();
}
