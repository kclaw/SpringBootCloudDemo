package com.example.orderservice.interfaces.rest;

import java.math.BigDecimal;
import java.util.List;

/**
 * CQRS + security: `customerId` is NOT accepted from JSON; the order's
 * customer is derived from the authenticated JWT. Only items are caller input.
 */
public record PlaceOrderRequest(List<Item> items) {

    public record Item(String productId, int quantity, BigDecimal unitPrice) {
    }
}
