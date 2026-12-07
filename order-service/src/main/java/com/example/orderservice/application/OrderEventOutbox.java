package com.example.orderservice.application;

import com.example.orderservice.application.port.EventOutbox;
import com.example.orderservice.domain.event.DomainEvent;
import com.example.orderservice.domain.model.Order;
import org.springframework.stereotype.Component;

/**
 * Translates aggregate events into outbox rows. Kept in the application layer
 * so the domain model has no knowledge of Redis or the outbox table.
 */
@Component
public class OrderEventOutbox {

    private final EventOutbox outbox;

    public OrderEventOutbox(EventOutbox outbox) {
        this.outbox = outbox;
    }

    public void publish(Order order) {
        for (DomainEvent event : order.pullEvents()) {
            outbox.append(event.aggregateType(), event.aggregateId(),
                    event.eventType(), event, event.occurredAt());
        }
    }
}
