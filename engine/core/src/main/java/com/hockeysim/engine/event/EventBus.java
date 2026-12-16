package com.hockeysim.engine.event;

import java.util.function.Consumer;

public interface EventBus {
    void publish(DomainEvent event);

    void subscribe(Consumer<DomainEvent> listener);
}
