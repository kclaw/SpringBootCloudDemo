package com.example.orderservice.domain.model;

import java.util.Objects;

/**
 * Immutable price breakdown produced by the pricing domain service and
 * stored with the order, so the quoted price survives later rule changes.
 */
public record OrderPricing(Money subtotal, Money discount, Money shipping, Money tax) {

    public OrderPricing {
        Objects.requireNonNull(subtotal, "subtotal");
        Objects.requireNonNull(discount, "discount");
        Objects.requireNonNull(shipping, "shipping");
        Objects.requireNonNull(tax, "tax");
        String currency = subtotal.currency();
        if (!currency.equals(discount.currency())
                || !currency.equals(shipping.currency())
                || !currency.equals(tax.currency())) {
            throw new IllegalArgumentException("all pricing amounts must share a currency");
        }
        if (discount.compareTo(subtotal) > 0) {
            throw new IllegalArgumentException("discount cannot exceed subtotal");
        }
    }

    public Money total() {
        return subtotal.subtract(discount).add(shipping).add(tax);
    }

    public String currency() {
        return subtotal.currency();
    }
}
