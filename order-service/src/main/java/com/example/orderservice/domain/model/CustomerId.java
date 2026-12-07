package com.example.orderservice.domain.model;

public record CustomerId(long value) {

    public CustomerId {
        if (value <= 0) {
            throw new IllegalArgumentException("customerId must be positive");
        }
    }
}
