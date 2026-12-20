package com.example.deliveryservice.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A notification as published by notification-service's GET /notifications.
 * Unknown fields are ignored so the consumer keeps working if the producer
 * adds information to the event map.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Notification(
        String eventId,
        String eventType,
        String aggregateType,
        String aggregateId,
        String occurredAt,
        String payload) {
}
