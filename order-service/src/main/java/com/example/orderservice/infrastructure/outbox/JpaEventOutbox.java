package com.example.orderservice.infrastructure.outbox;

import com.example.orderservice.application.port.EventOutbox;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Stores outbox rows in the same database/transaction as the order.
 * Publishing is performed later by {@link OutboxPublisher}.
 */
@Component
public class JpaEventOutbox implements EventOutbox {

    private final OutboxEventJpaRepository repository;
    private final ObjectMapper objectMapper;

    public JpaEventOutbox(OutboxEventJpaRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Override
    public void append(String aggregateType, String aggregateId, String eventType,
                       Object payload, Instant occurredAt) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            repository.save(new OutboxEventEntity(
                    aggregateType, aggregateId, eventType, json, occurredAt));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not serialize outbox payload", e);
        }
    }
}
