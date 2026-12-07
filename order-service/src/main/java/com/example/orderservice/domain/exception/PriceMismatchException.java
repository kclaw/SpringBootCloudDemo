package com.example.orderservice.domain.exception;

import com.example.orderservice.domain.model.Money;
import com.example.orderservice.domain.model.ProductId;

import java.math.BigDecimal;

/**
 * Raised when a caller supplies a unit price that no longer matches the
 * catalog. The catalog is the authority, so we fail instead of silently
 * charging a different amount than the caller saw.
 */
public class PriceMismatchException extends RuntimeException {

    private final ProductId productId;

    public PriceMismatchException(ProductId productId, BigDecimal requested, Money catalogPrice) {
        super("price for " + productId.value() + " is " + catalogPrice.amount()
                + " " + catalogPrice.currency() + ", request said " + requested);
        this.productId = productId;
    }

    public ProductId productId() {
        return productId;
    }
}
