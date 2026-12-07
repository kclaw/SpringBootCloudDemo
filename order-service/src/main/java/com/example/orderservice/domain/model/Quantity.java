package com.example.orderservice.domain.model;

/**
 * Positive quantity. A value object so "0 items" cannot reach the aggregate.
 */
public record Quantity(int value) implements Comparable<Quantity> {

    public Quantity {
        if (value <= 0) {
            throw new IllegalArgumentException("quantity must be positive");
        }
    }

    public Quantity plus(Quantity other) {
        return new Quantity(Math.addExact(value, other.value));
    }

    @Override
    public int compareTo(Quantity other) {
        return Integer.compare(value, other.value);
    }
}
