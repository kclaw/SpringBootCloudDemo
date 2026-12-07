package com.example.orderservice.interfaces.rest;

import com.example.orderservice.domain.model.Money;
import com.example.orderservice.domain.model.Order;
import com.example.orderservice.domain.model.OrderPricing;
import com.example.orderservice.infrastructure.persistence.OrderReadModel;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderResponse(
        String orderId,
        long customerId,
        String status,
        List<Line> lines,
        BigDecimal subtotal,
        BigDecimal discount,
        BigDecimal shipping,
        BigDecimal tax,
        BigDecimal total,
        String currency,
        Instant placedAt,
        Instant cancelledAt) {

    public record Line(String productId, String productName, int quantity,
                       BigDecimal unitPrice, BigDecimal lineTotal) {
    }

    public static OrderResponse from(Order order) {
        OrderPricing pricing = order.pricing();
        Money total = pricing.total();
        List<Line> lines = order.lines().stream()
                .map(line -> new Line(
                        line.productId().value(),
                        line.productName(),
                        line.quantity().value(),
                        line.unitPrice().amount(),
                        line.lineTotal().amount()))
                .toList();
        return new OrderResponse(
                order.id().value(),
                order.customerId().value(),
                order.status().name(),
                lines,
                pricing.subtotal().amount(),
                pricing.discount().amount(),
                pricing.shipping().amount(),
                pricing.tax().amount(),
                total.amount(),
                total.currency(),
                order.placedAt(),
                order.cancelledAt());
    }

    /** CQRS read side: map from the denormalized read model, not the write aggregate. */
    public static OrderResponse from(OrderReadModel model) {
        List<Line> lines = model.getLines().stream()
                .map(line -> new Line(
                        line.getProductId(),
                        line.getProductName(),
                        line.getQuantity(),
                        line.getUnitPrice(),
                        line.getLineTotal()))
                .toList();
        return new OrderResponse(
                model.getOrderId(),
                model.getCustomerId(),
                model.getStatus(),
                lines,
                model.getSubtotal(),
                model.getDiscount(),
                model.getShipping(),
                model.getTax(),
                model.getTotal(),
                model.getCurrency(),
                model.getPlacedAt(),
                model.getCancelledAt());
    }
}
