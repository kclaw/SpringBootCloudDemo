package com.example.orderservice.application.port;

import java.time.Instant;

/**
 * Transactional outbox port. The implementation must persist the message
 * in the same local transaction as the aggregate change.
 */
public interface EventOutbox {

    void append(String aggregateType, String aggregateId, String eventType,
                Object payload, Instant occurredAt);
}
