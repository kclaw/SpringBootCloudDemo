package com.example.orderservice.domain.event;

import com.example.orderservice.domain.model.Order;
import com.example.orderservice.domain.model.OrderLine;
import com.example.orderservice.domain.model.OrderPricing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Domain event published when an order is placed. It carries the priced
 * snapshot so downstream services do not have to re-run pricing rules.
 */
public record OrderPlacedEvent(
        String orderId,
        long customerId,
        List<Line> lines,
        Breakdown pricing,
        Instant occurredAt) implements DomainEvent {

    public record Line(String productId, String productName, int quantity, BigDecimal unitPrice) {
    }

    public record Breakdown(
            BigDecimal subtotal,
            BigDecimal discount,
            BigDecimal shipping,
            BigDecimal tax,
            BigDecimal total,
            String currency) {
    }

    public static OrderPlacedEvent from(Order order) {
        OrderPricing pricing = order.pricing();
        return new OrderPlacedEvent(
                order.id().value(),
                order.customerId().value(),
                order.lines().stream()
                        .map(OrderPlacedEvent::line)
                        .toList(),
                new Breakdown(
                        pricing.subtotal().amount(),
                        pricing.discount().amount(),
                        pricing.shipping().amount(),
                        pricing.tax().amount(),
                        pricing.total().amount(),
                        pricing.currency()),
                order.placedAt());
    }

    private static Line line(OrderLine line) {
        return new Line(
                line.productId().value(),
                line.productName(),
                line.quantity().value(),
                line.unitPrice().amount());
    }

    @Override
    public String eventType() {
        return "OrderPlaced";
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
