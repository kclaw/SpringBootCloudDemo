package com.example.orderservice.domain.exception;

import com.example.orderservice.domain.model.ProductId;

public class InsufficientStockException extends RuntimeException {

    private final ProductId productId;
    private final int requested;
    private final int available;

    public InsufficientStockException(ProductId productId, int requested, int available) {
        super("product " + productId.value() + " has " + available
                + " unit(s) available, requested " + requested);
        this.productId = productId;
        this.requested = requested;
        this.available = available;
    }

    public ProductId productId() {
        return productId;
    }

    public int requested() {
        return requested;
    }

    public int available() {
        return available;
    }
}
