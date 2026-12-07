package com.example.orderservice.domain.model;

import com.example.orderservice.domain.exception.InsufficientStockException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductTest {

    private final Product product = Product.create(
            new ProductId("keyboard"),
            "Mechanical Keyboard",
            new Money(new BigDecimal("49.99"), "USD"),
            3);

    @Test
    void reservesAndReleasesStock() {
        product.reserve(new Quantity(2));
        assertThat(product.available()).isEqualTo(1);

        product.release(new Quantity(2));
        assertThat(product.available()).isEqualTo(3);
    }

    @Test
    void refusesToReserveMoreThanAvailable() {
        assertThatThrownBy(() -> product.reserve(new Quantity(4)))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("keyboard");
        // stock unchanged on failure
        assertThat(product.available()).isEqualTo(3);
    }

    @Test
    void rejectsInvalidShape() {
        assertThatThrownBy(() -> new Quantity(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ProductId("no spaces"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
