package com.example.orderservice.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * Use-case input. {@code unitPrice} is optional: the catalog is the price
 * authority. When supplied it must match, which keeps older clients honest.
 */
public record PlaceOrderCommand(long customerId, List<Item> items) {

    public record Item(String productId, int quantity, BigDecimal unitPrice) {
    }
}
