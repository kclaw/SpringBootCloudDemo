package com.example.orderservice.domain.model;

import com.example.orderservice.domain.exception.InsufficientStockException;

import java.util.Objects;

/**
 * Product aggregate: catalog data plus its available stock. Reserving and
 * releasing stock are invariants of this aggregate, not of the order.
 */
public final class Product {

    private final ProductId id;
    private final String name;
    private final Money price;
    private int available;

    private Product(ProductId id, String name, Money price, int available) {
        this.id = Objects.requireNonNull(id, "id");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        this.name = name;
        this.price = Objects.requireNonNull(price, "price");
        if (available < 0) {
            throw new IllegalArgumentException("available must not be negative");
        }
        this.available = available;
    }

    public static Product create(ProductId id, String name, Money price, int available) {
        return new Product(id, name, price, available);
    }

    public static Product restore(ProductId id, String name, Money price, int available) {
        return new Product(id, name, price, available);
    }

    public void reserve(Quantity quantity) {
        Objects.requireNonNull(quantity, "quantity");
        if (available < quantity.value()) {
            throw new InsufficientStockException(id, quantity.value(), available);
        }
        available -= quantity.value();
    }

    public void release(Quantity quantity) {
        Objects.requireNonNull(quantity, "quantity");
        available = Math.addExact(available, quantity.value());
    }

    public ProductId id() {
        return id;
    }

    public String name() {
        return name;
    }

    public Money price() {
        return price;
    }

    public int available() {
        return available;
    }

    public boolean hasStockFor(Quantity quantity) {
        return available >= quantity.value();
    }
}
