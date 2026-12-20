package com.example.deliveryservice.domain;

import java.time.Instant;

/**
 * A delivery attempt derived from one notification event.
 *
 * eventId is the idempotency key: one notification is delivered at most once.
 */
public record Delivery(
        String id,
        String eventId,
        String eventType,
        String aggregateId,
        DeliveryChannel channel,
        String recipient,
        DeliveryStatus status,
        int attempts,
        Instant createdAt,
        Instant deliveredAt) {
}
