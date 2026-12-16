package com.hockeysim.engine.storage;

import java.util.Optional;

public interface CalendarStateRepository {
    void save(CalendarStateRecord state);

    Optional<CalendarStateRecord> find();
}
