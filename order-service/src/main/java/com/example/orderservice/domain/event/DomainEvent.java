package com.example.orderservice.domain.event;

import java.time.Instant;

/**
 * Marker for events raised by aggregates. The application layer translates
 * these into outbox rows; the domain never knows about Redis or the outbox.
 */
public interface DomainEvent {

    String eventType();

    String aggregateType();

    String aggregateId();

    Instant occurredAt();
}
