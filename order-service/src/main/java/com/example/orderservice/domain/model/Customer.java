package com.example.orderservice.domain.model;

import java.util.Objects;

public record Customer(CustomerId id, String displayName, MembershipLevel level, boolean active) {

    public Customer {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(level, "level");
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("displayName must not be blank");
        }
    }
}
