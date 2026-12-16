package com.hockeysim.engine.event;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class InMemoryEventBus implements EventBus {
    private final List<Consumer<DomainEvent>> listeners = new ArrayList<>();

    @Override
    public void publish(DomainEvent event) {
        for (Consumer<DomainEvent> listener : listeners) {
            listener.accept(event);
        }
    }

    @Override
    public void subscribe(Consumer<DomainEvent> listener) {
        listeners.add(listener);
    }
}
