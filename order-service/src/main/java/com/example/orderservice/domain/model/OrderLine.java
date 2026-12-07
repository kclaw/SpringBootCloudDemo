package com.example.orderservice.domain.model;

import java.util.Objects;

/**
 * Entity inside the Order aggregate. The product name and unit price are a
 * snapshot taken when the line is created, so a later catalog change cannot
 * rewrite the history of an existing order.
 */
public record OrderLine(ProductId productId, String productName, Quantity quantity, Money unitPrice) {

    public OrderLine {
        Objects.requireNonNull(productId, "productId");
        if (productName == null || productName.isBlank()) {
            throw new IllegalArgumentException("productName must not be blank");
        }
        Objects.requireNonNull(quantity, "quantity");
        Objects.requireNonNull(unitPrice, "unitPrice");
    }

    public Money lineTotal() {
        return unitPrice.multiply(quantity.value());
    }
}
