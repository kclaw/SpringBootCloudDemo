package com.example.orderservice.domain.model;

/**
 * Product identifier in this bounded context. The catalog is the authority
 * for names and prices; callers only choose a product and a quantity.
 */
public record ProductId(String value) {

    public ProductId {
        if (value == null || !value.matches("[A-Za-z0-9._-]{1,64}")) {
            throw new IllegalArgumentException(
                    "productId must match [A-Za-z0-9._-]{1,64}");
        }
    }
}
