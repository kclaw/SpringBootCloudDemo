package com.example.orderservice.domain.exception;

import com.example.orderservice.domain.model.ProductId;

public class UnknownProductException extends RuntimeException {

    private final ProductId productId;

    public UnknownProductException(ProductId productId) {
        super("product " + productId.value() + " is not in the catalog");
        this.productId = productId;
    }

    public ProductId productId() {
        return productId;
    }
}
