package com.example.orderservice.domain.event;

import com.example.orderservice.domain.model.Order;

import java.time.Instant;

/**
 * Raised when an order is cancelled. Stock release is performed by the
 * application layer through the stock allocation domain service.
 */
public record OrderCancelledEvent(
        String orderId,
        long customerId,
        String reason,
        Instant occurredAt) implements DomainEvent {

    public static OrderCancelledEvent from(Order order, String reason) {
        return new OrderCancelledEvent(
                order.id().value(),
                order.customerId().value(),
                reason,
                order.cancelledAt());
    }

    @Override
    public String eventType() {
        return "OrderCancelled";
    }

    @Override
    public String aggregateType() {
        return "Order";
    }

    @Override
    public String aggregateId() {
        return orderId;
    }
}
